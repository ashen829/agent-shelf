package com.agentshelf.rules.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductPrice;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.rules.OrderLine;
import com.agentshelf.rules.OrderQuote;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceTier;
import com.agentshelf.rules.RuleSet;
import com.agentshelf.rules.internal.domain.SettingsRules;
import com.agentshelf.rules.internal.domain.SupplierRules;
import com.agentshelf.rules.internal.domain.TierSchedule;
import com.agentshelf.rules.internal.persistence.SupplierRulesRepository;
import com.agentshelf.rules.internal.persistence.TierScheduleRepository;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in supplier's order rules, and checking an order against them. */
@Service
public class SettingsService {

  static final String CHANGED =
      "Someone else changed these rules. Reload the page to see their version, then try again.";

  /** Products looked at when counting quantity prices held back by the maximum discount. */
  static final int MAX_PRODUCTS = 5_000;

  private final SupplierRulesRepository repository;
  private final TierScheduleRepository schedules;
  private final CatalogApi catalog;
  private final IdentityApi identity;
  private final PriceCalculator calculator;

  SettingsService(
      SupplierRulesRepository repository,
      TierScheduleRepository schedules,
      CatalogApi catalog,
      IdentityApi identity,
      PriceCalculator calculator) {
    this.repository = repository;
    this.schedules = schedules;
    this.catalog = catalog;
    this.identity = identity;
    this.calculator = calculator;
  }

  @Transactional(readOnly = true)
  public SettingsView get(CurrentUser user) {
    CurrencyCode currency = identity.supplierCurrency(user.supplierId());
    return repository
        .findBySupplierId(user.supplierId())
        .map(r -> view(user, r.toRuleSet(), currency, r.version()))
        .orElseGet(() -> view(user, RuleSet.defaults(), currency, null));
  }

  /**
   * Saves every rule. {@code version} is the one the supplier loaded, or null if they never saved
   * any; if someone saved in between, nothing changes.
   *
   * @throws com.agentshelf.shared.DomainException if a rule is invalid
   * @throws ConflictException if the rules changed since they were loaded
   */
  @Transactional
  public SettingsView save(CurrentUser user, @Nullable Long version, RuleSet input) {
    RuleSet valid = SettingsRules.validate(input);
    CurrencyCode currency = identity.supplierCurrency(user.supplierId());
    Optional<SupplierRules> existing = repository.findBySupplierId(user.supplierId());
    Instant now = Instant.now();
    SupplierRules saved;
    if (existing.isPresent()) {
      saved = existing.get();
      if (version == null || saved.version() != version) {
        throw new ConflictException(CHANGED);
      }
      saved.replace(valid, now);
    } else {
      if (version != null) {
        throw new ConflictException(CHANGED);
      }
      saved = new SupplierRules(user.supplierId(), currency, valid, now);
    }
    try {
      saved = repository.saveAndFlush(saved);
    } catch (DataIntegrityViolationException e) {
      if (String.valueOf(e.getMostSpecificCause().getMessage())
          .contains("supplier_rules_supplier_uk")) {
        throw new ConflictException(CHANGED);
      }
      throw e;
    }
    return view(user, saved.toRuleSet(), currency, saved.version());
  }

  /** What this order would cost now, and whether the supplier's rules accept it. */
  @Transactional(readOnly = true)
  public OrderQuote previewOrder(
      CurrentUser user, List<OrderLine> lines, @Nullable String deliveryArea) {
    return calculator.quoteOrder(user.supplierId(), lines, deliveryArea, Instant.now());
  }

  private SettingsView view(
      CurrentUser user, RuleSet rules, CurrencyCode currency, @Nullable Long version) {
    return new SettingsView(rules, currency, version, productsLimited(user.supplierId(), rules));
  }

  /** How many products have a quantity price deeper than the maximum discount. */
  private int productsLimited(UUID supplierId, RuleSet rules) {
    if (rules.maxDiscountPercent() == null) {
      return 0;
    }
    List<TierSchedule> all = schedules.findBySupplierId(supplierId);
    if (all.isEmpty()) {
      return 0;
    }
    Map<UUID, Money> prices =
        catalog.prices(supplierId, MAX_PRODUCTS).stream()
            .collect(Collectors.toMap(ProductPrice::id, ProductPrice::price, (a, b) -> a));
    int limited = 0;
    for (TierSchedule schedule : all) {
      Money base = prices.get(schedule.productId());
      Money lowest = base == null ? null : rules.lowestPrice(base);
      if (lowest != null && deeper(schedule.tiers(), lowest)) {
        limited++;
      }
    }
    return limited;
  }

  private static boolean deeper(List<PriceTier> tiers, Money lowest) {
    return tiers.stream().anyMatch(t -> t.unitPrice().amount().compareTo(lowest.amount()) < 0);
  }
}
