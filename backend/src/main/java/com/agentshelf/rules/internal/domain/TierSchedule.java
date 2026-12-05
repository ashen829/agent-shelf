package com.agentshelf.rules.internal.domain;

import com.agentshelf.rules.PriceTier;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A supplier's quantity prices for one product. Saved as a whole: the supplier sends the full list
 * and {@code version}, so two people editing at once can't silently overwrite each other.
 */
@Entity
@Table(schema = "rules", name = "tier_schedule")
public class TierSchedule {

  @Id private UUID id;
  private UUID supplierId;
  private UUID productId;
  private String currency;

  @OneToMany(mappedBy = "schedule", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("minQuantity")
  private List<PriceTierRow> tiers = new ArrayList<>();

  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected TierSchedule() {}

  public TierSchedule(
      UUID supplierId, UUID productId, CurrencyCode currency, List<PriceTier> tiers, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.productId = productId;
    this.currency = currency.value();
    this.createdAt = now;
    this.updatedAt = now;
    replaceTiers(tiers, now);
  }

  /** Replaces every quantity price. The tiers must already have passed {@link TierRules}. */
  public void replaceTiers(List<PriceTier> newTiers, Instant now) {
    tiers.clear();
    newTiers.forEach(t -> tiers.add(new PriceTierRow(this, supplierId, t)));
    updatedAt = now;
  }

  /** The quantity prices, lowest quantity first. */
  public List<PriceTier> tiers() {
    CurrencyCode code = new CurrencyCode(currency);
    return tiers.stream()
        .sorted(Comparator.comparingInt(PriceTierRow::minQuantity))
        .map(row -> new PriceTier(row.minQuantity(), new Money(row.unitPrice(), code)))
        .toList();
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public UUID productId() {
    return productId;
  }

  public long version() {
    return version == null ? 0 : version;
  }
}
