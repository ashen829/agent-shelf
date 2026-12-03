package com.agentshelf.rules.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductPrice;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceQuote;
import com.agentshelf.rules.PriceTier;
import com.agentshelf.rules.internal.domain.TierRules;
import com.agentshelf.rules.internal.domain.TierSchedule;
import com.agentshelf.rules.internal.persistence.TierScheduleRepository;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quantity price use cases for the signed-in supplier's products. */
@Service
public class TierService {

  static final String NOT_FOUND = "Product not found.";
  static final String CHANGED =
      "Someone else changed these quantity prices. Reload the page to see their version, then try"
          + " again.";

  private final CatalogApi catalog;
  private final TierScheduleRepository schedules;

  TierService(CatalogApi catalog, TierScheduleRepository schedules) {
    this.catalog = catalog;
    this.schedules = schedules;
  }

  @Transactional(readOnly = true)
  public TierView get(CurrentUser user, UUID productId) {
    ProductPrice product = product(user, productId);
    return schedules
        .findBySupplierIdAndProductId(user.supplierId(), productId)
        .map(s -> new TierView(product.price(), s.version(), s.tiers()))
        .orElseGet(() -> new TierView(product.price(), null, List.of()));
  }

  /**
   * Saves the whole list of quantity prices. {@code version} is the one the supplier loaded, or
   * null if they loaded a product without any; if someone saved in between, nothing changes.
   *
   * @throws com.agentshelf.shared.DomainException if the tiers break a rule
   * @throws ConflictException if the prices changed since they were loaded
   */
  @Transactional
  public TierView save(
      CurrentUser user, UUID productId, @Nullable Long version, List<PriceTier> tiers) {
    ProductPrice product = product(user, productId);
    List<PriceTier> valid = TierRules.validate(product.price(), tiers);
    Optional<TierSchedule> existing =
        schedules.findBySupplierIdAndProductId(user.supplierId(), productId);
    Instant now = Instant.now();
    TierSchedule schedule;
    if (existing.isPresent()) {
      schedule = existing.get();
      if (version == null || schedule.version() != version) {
        throw new ConflictException(CHANGED);
      }
      schedule.replaceTiers(valid, now);
    } else {
      if (version != null) {
        throw new ConflictException(CHANGED);
      }
      if (valid.isEmpty()) {
        return new TierView(product.price(), null, List.of());
      }
      schedule =
          new TierSchedule(
              user.supplierId(),
              productId,
              new CurrencyCode(product.price().currency().value()),
              valid,
              now);
    }
    try {
      schedule = schedules.saveAndFlush(schedule);
    } catch (DataIntegrityViolationException e) {
      // Two first saves for the same product at the same moment: the unique index decides.
      if (String.valueOf(e.getMostSpecificCause().getMessage())
          .contains("tier_schedule_supplier_product_uk")) {
        throw new ConflictException(CHANGED);
      }
      throw e;
    }
    return new TierView(product.price(), schedule.version(), schedule.tiers());
  }

  /**
   * What the given quantities would cost, with these tiers (not saved) or, if {@code tiers} is
   * null, with the saved ones. The tiers must pass the same rules as a save.
   */
  @Transactional(readOnly = true)
  public List<PriceQuote> preview(
      CurrentUser user,
      UUID productId,
      @Nullable List<PriceTier> tiers,
      Collection<Integer> quantities) {
    ProductPrice product = product(user, productId);
    List<PriceTier> used =
        tiers != null
            ? TierRules.validate(product.price(), tiers)
            : schedules
                .findBySupplierIdAndProductId(user.supplierId(), productId)
                .map(TierSchedule::tiers)
                .orElse(List.of());
    return quantities.stream()
        .map(q -> PriceCalculator.calculate(product.price(), used, q))
        .toList();
  }

  /** Which of these products (at most 100) have at least one quantity price. */
  @Transactional(readOnly = true)
  public List<UUID> withTiers(CurrentUser user, Collection<UUID> productIds) {
    if (productIds.isEmpty()) {
      return List.of();
    }
    return schedules.productIdsWithTiers(user.supplierId(), productIds);
  }

  private ProductPrice product(CurrentUser user, UUID productId) {
    return catalog
        .productPrice(user.supplierId(), productId)
        .orElseThrow(() -> new NotFoundException(NOT_FOUND));
  }
}
