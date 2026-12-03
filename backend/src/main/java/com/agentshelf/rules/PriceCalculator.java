package com.agentshelf.rules;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductPrice;
import com.agentshelf.rules.internal.domain.TierSchedule;
import com.agentshelf.rules.internal.persistence.TierScheduleRepository;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that works out what a quantity of a product costs. Dashboard previews, the agent
 * gateway (M4) and quotes (M5) all use it, so a price never differs between screens.
 *
 * <p>Rules (ADR 0007): quantity prices are fixed unit prices; the highest tier reached applies to
 * <em>all</em> units; and the price is never above the base price, even if the supplier lowered the
 * base price after setting the tiers.
 */
@Component
public class PriceCalculator {

  /** Largest quantity accepted. Keeps totals sane, and agents can't ask for absurd numbers. */
  public static final int MAX_QUANTITY = 10_000_000;

  private final CatalogApi catalog;
  private final TierScheduleRepository schedules;

  PriceCalculator(CatalogApi catalog, TierScheduleRepository schedules) {
    this.catalog = catalog;
    this.schedules = schedules;
  }

  /**
   * The price of {@code quantity} units of one of the supplier's products, with its saved tiers.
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
    List<PriceTier> tiers =
        schedules
            .findBySupplierIdAndProductId(supplierId, productId)
            .map(TierSchedule::tiers)
            .orElse(List.of());
    return calculate(product.price(), tiers, quantity);
  }

  /**
   * The pure calculation, without any data access.
   *
   * @param tiers in any order; tiers in another currency than the base price are rejected
   * @throws DomainException if the quantity is below 1 or above {@link #MAX_QUANTITY}
   */
  public static PriceQuote calculate(Money basePrice, List<PriceTier> tiers, int quantity) {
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
    Money total = new Money(unit.amount().multiply(BigDecimal.valueOf(quantity)), unit.currency());
    return new PriceQuote(quantity, unit, total, applied, basePrice);
  }
}
