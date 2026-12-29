package com.agentshelf.rules;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductPrice;
import com.agentshelf.rules.internal.domain.SupplierRules;
import com.agentshelf.rules.internal.domain.TierSchedule;
import com.agentshelf.rules.internal.persistence.SupplierRulesRepository;
import com.agentshelf.rules.internal.persistence.TierScheduleRepository;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that works out what products cost and whether an order is acceptable. Dashboard
 * previews, the agent gateway (M4) and quotes (M5) all use it, so a price never differs between
 * screens.
 *
 * <p>Rules (ADR 0007, 0008): quantity prices are fixed unit prices; the highest tier reached
 * applies to <em>all</em> units; a price is never above the base price, and never below the
 * supplier's maximum discount; an order must reach the minimum order value and go to an area the
 * supplier delivers to; a quote is valid for the supplier's number of days.
 */
@Component
public class PriceCalculator {

  /** Largest quantity accepted. Keeps totals sane, and agents can't ask for absurd numbers. */
  public static final int MAX_QUANTITY = 10_000_000;

  /** Most products priced at once by {@link #fromPrices}. */
  public static final int MAX_FROM_PRICES = 100;

  /** Most lines in one order. */
  public static final int MAX_ORDER_LINES = 50;

  private final CatalogApi catalog;
  private final TierScheduleRepository schedules;
  private final SupplierRulesRepository rules;

  PriceCalculator(
      CatalogApi catalog, TierScheduleRepository schedules, SupplierRulesRepository rules) {
    this.catalog = catalog;
    this.schedules = schedules;
    this.rules = rules;
  }

  /** One product in an order, with what the calculation needs to know about it. */
  public record Line(
      UUID productId,
      String sku,
      Money basePrice,
      List<PriceTier> tiers,
      @Nullable Integer minimumQuantity,
      int quantity) {}

  /** The supplier's saved order rules, or the defaults if they never saved any. */
  @Transactional(readOnly = true)
  public RuleSet rules(UUID supplierId) {
    return rules
        .findBySupplierId(supplierId)
        .map(SupplierRules::toRuleSet)
        .orElseGet(RuleSet::defaults);
  }

  /**
   * The price of {@code quantity} units of one of the supplier's products, with its saved tiers and
   * the supplier's maximum discount.
   *
   * @throws NotFoundException if the supplier has no such product
   * @throws DomainException if the quantity is out of range
   */
  @Transactional(readOnly = true)
  public PriceQuote quote(UUID supplierId, UUID productId, int quantity) {
    ProductPrice product =
        catalog
            .productPrice(supplierId, productId)
            .orElseThrow(() -> new NotFoundException("Product not found."));
    return calculate(
        product.price(),
        tiers(supplierId, productId),
        rules(supplierId).maxDiscountPercent(),
        quantity);
  }

  /**
   * Like {@link #quote} but only for an active product.
   *
   * @throws NotFoundException if the product is archived or not the supplier's
   * @throws DomainException if the quantity is out of range
   */
  @Transactional(readOnly = true)
  public PriceQuote quoteActive(UUID supplierId, UUID productId, int quantity) {
    ProductPrice product =
        catalog
            .activeProductPrice(supplierId, productId)
            .orElseThrow(() -> new NotFoundException("Product not found."));
    return calculate(
        product.price(),
        tiers(supplierId, productId),
        rules(supplierId).maxDiscountPercent(),
        quantity);
  }

  /**
   * The quantity prices of one of the supplier's products as a buyer gets them, lowest quantity
   * first, after the supplier's maximum discount. A saved price that is not below the base price
   * never applies, so it is left out.
   */
  @Transactional(readOnly = true)
  public List<TierPrice> tierPrices(UUID supplierId, UUID productId, Money basePrice) {
    BigDecimal maxDiscount = rules(supplierId).maxDiscountPercent();
    List<PriceTier> saved = tiers(supplierId, productId);
    List<TierPrice> prices = new ArrayList<>();
    for (PriceTier tier :
        saved.stream().sorted(Comparator.comparingInt(PriceTier::minQuantity)).toList()) {
      int quantity = Math.min(tier.minQuantity(), MAX_QUANTITY);
      PriceQuote quote = calculate(basePrice, saved, maxDiscount, quantity);
      if (quote.tierMinQuantity() != null) {
        prices.add(
            new TierPrice(tier.minQuantity(), quote.unitPrice(), quote.limitedByMaxDiscount()));
      }
    }
    return List.copyOf(prices);
  }

  /**
   * What an order of the supplier's active products would cost and whether the supplier accepts it,
   * if it were quoted at {@code now}.
   *
   * @throws NotFoundException if a product is not one of the supplier's active products
   * @throws DomainException if the order breaks a basic rule (no lines, too many, a product twice,
   *     a quantity out of range)
   */
  @Transactional(readOnly = true)
  public OrderQuote quoteOrder(
      UUID supplierId, List<OrderLine> order, @Nullable String deliveryArea, Instant now) {
    checkShape(order.stream().map(OrderLine::productId).toList());
    List<Line> lines = new ArrayList<>();
    for (OrderLine line : order) {
      ProductPrice product =
          catalog
              .activeProductPrice(supplierId, line.productId())
              .orElseThrow(() -> new NotFoundException("Product not found."));
      lines.add(
          new Line(
              product.id(),
              product.sku(),
              product.price(),
              tiers(supplierId, product.id()),
              product.minOrderQty(),
              line.quantity()));
    }
    return order(lines, rules(supplierId), deliveryArea, now);
  }

  /**
   * The lowest unit price each of these products can reach, for a "from" price: the price at the
   * largest quantity, with the product's saved tiers and the supplier's maximum discount. A product
   * without quantity prices is simply its base price.
   *
   * @param basePrices the products' base prices by product ID, at most 100 of them
   */
  @Transactional(readOnly = true)
  public Map<UUID, Money> fromPrices(UUID supplierId, Map<UUID, Money> basePrices) {
    return basePrices.isEmpty()
        ? Map.of()
        : fromPricesOfSeveral(Map.of(supplierId, basePrices)).getOrDefault(supplierId, Map.of());
  }

  /**
   * {@link #fromPrices} for products of several suppliers: each with its own supplier's limits.
   *
   * @param basePrices by supplier ID, the base prices by product ID, at most 100 in all
   */
  @Transactional(readOnly = true)
  public Map<UUID, Map<UUID, Money>> fromPricesOfSeveral(Map<UUID, Map<UUID, Money>> basePrices) {
    Set<UUID> ids = new HashSet<>();
    basePrices.values().forEach(prices -> ids.addAll(prices.keySet()));
    if (ids.isEmpty()) {
      return Map.of();
    }
    if (ids.size() > MAX_FROM_PRICES) {
      throw new DomainException("At most " + MAX_FROM_PRICES + " products at a time.");
    }
    Map<UUID, RuleSet> limits = new HashMap<>();
    rules
        .findBySupplierIdIn(basePrices.keySet())
        .forEach(r -> limits.put(r.supplierId(), r.toRuleSet()));
    record Owned(UUID supplierId, UUID productId) {}
    Map<Owned, List<PriceTier>> tiers = new HashMap<>();
    for (TierSchedule schedule :
        schedules.findBySupplierIdInAndProductIdIn(basePrices.keySet(), ids)) {
      tiers.put(new Owned(schedule.supplierId(), schedule.productId()), schedule.tiers());
    }
    Map<UUID, Map<UUID, Money>> from = new HashMap<>();
    basePrices.forEach((supplierId, prices) -> {
      BigDecimal maxDiscount =
          limits.getOrDefault(supplierId, RuleSet.defaults()).maxDiscountPercent();
      Map<UUID, Money> lowest = new HashMap<>();
      prices.forEach((id, base) ->
          lowest.put(
              id,
              calculate(
                      base,
                      tiers.getOrDefault(new Owned(supplierId, id), List.of()),
                      maxDiscount,
                      MAX_QUANTITY)
                  .unitPrice()));
      from.put(supplierId, Map.copyOf(lowest));
    });
    return Map.copyOf(from);
  }

  private List<PriceTier> tiers(UUID supplierId, UUID productId) {
    return schedules
        .findBySupplierIdAndProductId(supplierId, productId)
        .map(TierSchedule::tiers)
        .orElse(List.of());
  }

  /** {@link #calculate(Money, List, BigDecimal, int)} with no discount limit. */
  public static PriceQuote calculate(Money basePrice, List<PriceTier> tiers, int quantity) {
    return calculate(basePrice, tiers, null, quantity);
  }

  /**
   * The pure price calculation, without any data access.
   *
   * @param tiers in any order; tiers in another currency than the base price are rejected
   * @param maxDiscountPercent the supplier's limit, or null for none
   * @throws DomainException if the quantity is below 1 or above {@link #MAX_QUANTITY}
   */
  public static PriceQuote calculate(
      Money basePrice,
      List<PriceTier> tiers,
      @Nullable BigDecimal maxDiscountPercent,
      int quantity) {
    if (quantity < 1 || quantity > MAX_QUANTITY) {
      throw new DomainException("Quantity must be between 1 and " + MAX_QUANTITY + ".");
    }
    PriceTier best = null;
    for (PriceTier tier : tiers) {
      if (!tier.unitPrice().currency().equals(basePrice.currency())) {
        throw new IllegalArgumentException("A quantity price is in another currency.");
      }
      if (tier.minQuantity() <= quantity
          && (best == null || tier.minQuantity() > best.minQuantity())) {
        best = tier;
      }
    }
    Money unit = basePrice;
    Integer applied = null;
    if (best != null && best.unitPrice().amount().compareTo(basePrice.amount()) < 0) {
      unit = best.unitPrice();
      applied = best.minQuantity();
    }
    boolean limited = false;
    Money lowest = RuleSet.lowestPrice(basePrice, maxDiscountPercent);
    if (lowest != null && unit.amount().compareTo(lowest.amount()) < 0) {
      unit = lowest;
      limited = true;
    }
    Money total = new Money(unit.amount().multiply(BigDecimal.valueOf(quantity)), unit.currency());
    return new PriceQuote(quantity, unit, total, applied, basePrice, limited);
  }

  /**
   * The pure order check, without any data access.
   *
   * @param deliveryArea where the order would go, or null if not known
   * @param now when the quote would be made, for its expiry
   * @throws DomainException if the order breaks a basic rule
   */
  public static OrderQuote order(
      List<Line> lines, RuleSet rules, @Nullable String deliveryArea, Instant now) {
    checkShape(lines.stream().map(Line::productId).toList());
    List<OrderLineQuote> quotes = new ArrayList<>();
    BigDecimal subtotal = BigDecimal.ZERO;
    Money first = lines.getFirst().basePrice();
    for (Line line : lines) {
      if (!line.basePrice().currency().equals(first.currency())) {
        throw new IllegalArgumentException("An order's products are in different currencies.");
      }
      PriceQuote price =
          calculate(line.basePrice(), line.tiers(), rules.maxDiscountPercent(), line.quantity());
      quotes.add(new OrderLineQuote(line.productId(), line.sku(), price, line.minimumQuantity()));
      subtotal = subtotal.add(price.total().amount());
    }
    Money total = new Money(subtotal, first.currency());
    Money minimum = rules.minimumOrder();
    boolean meetsMinimum = minimum == null || subtotal.compareTo(minimum.amount()) >= 0;
    String area =
        rules
            .deliveryAreaFor(deliveryArea)
            .orElse(deliveryArea == null || deliveryArea.isBlank() ? null : deliveryArea.strip());
    return new OrderQuote(
        quotes,
        total,
        minimum,
        meetsMinimum,
        area,
        rules.deliversTo(deliveryArea),
        now.plus(Duration.ofDays(rules.quoteExpiryDays())));
  }

  private static void checkShape(List<UUID> productIds) {
    if (productIds.isEmpty() || productIds.size() > MAX_ORDER_LINES) {
      throw new DomainException("An order has 1 to " + MAX_ORDER_LINES + " products.");
    }
    Set<UUID> seen = new HashSet<>();
    for (UUID id : productIds) {
      if (!seen.add(id)) {
        throw new DomainException("Each product can be in an order only once.");
      }
    }
  }
}
