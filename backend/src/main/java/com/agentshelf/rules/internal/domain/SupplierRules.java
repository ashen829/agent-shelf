package com.agentshelf.rules.internal.domain;

import com.agentshelf.rules.RuleSet;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.Money;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A supplier's order rules. Saved as a whole with the version the supplier loaded, so two people
 * editing at once can't silently overwrite each other. The values must already have passed {@link
 * SettingsRules}.
 */
@Entity
@Table(schema = "rules", name = "supplier_rules")
public class SupplierRules {

  @Id private UUID id;
  private UUID supplierId;
  private String currency;
  private @Nullable BigDecimal minOrderAmount;
  private @Nullable BigDecimal maxDiscountPercent;
  private int quoteExpiryDays;

  @OneToMany(mappedBy = "rules", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("name")
  private List<DeliveryAreaRow> deliveryAreas = new ArrayList<>();

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected SupplierRules() {}

  public UUID supplierId() {
    return supplierId;
  }

  public SupplierRules(UUID supplierId, CurrencyCode currency, RuleSet rules, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.currency = currency.value();
    this.createdAt = now;
    this.updatedAt = now;
    replace(rules, now);
  }

  /** Replaces every rule. */
  public void replace(RuleSet rules, Instant now) {
    Money minimum = rules.minimumOrder();
    this.minOrderAmount = minimum == null ? null : minimum.amount();
    this.maxDiscountPercent = rules.maxDiscountPercent();
    this.quoteExpiryDays = rules.quoteExpiryDays();
    this.deliveryAreas.clear();
    rules.deliveryAreas().forEach(a -> deliveryAreas.add(new DeliveryAreaRow(this, supplierId, a)));
    this.updatedAt = now;
  }

  public RuleSet toRuleSet() {
    BigDecimal minimum = minOrderAmount;
    return new RuleSet(
        minimum == null ? null : new Money(minimum, new CurrencyCode(currency)),
        maxDiscountPercent == null ? null : maxDiscountPercent.stripTrailingZeros(),
        quoteExpiryDays,
        deliveryAreas.stream().map(DeliveryAreaRow::name).toList());
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public long version() {
    return version == null ? 0 : version;
  }
}
