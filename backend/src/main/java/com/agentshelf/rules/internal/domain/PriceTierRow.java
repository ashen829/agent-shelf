package com.agentshelf.rules.internal.domain;

import com.agentshelf.rules.PriceTier;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * One quantity price of a {@link TierSchedule}: from {@code minQuantity} units, {@code unitPrice}
 * each.
 */
@Entity
@Table(schema = "rules", name = "price_tier")
public class PriceTierRow {

  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "tier_schedule_id")
  private TierSchedule schedule;

  private UUID supplierId;
  private int minQuantity;
  private BigDecimal unitPrice;

  protected PriceTierRow() {}

  PriceTierRow(TierSchedule schedule, UUID supplierId, PriceTier tier) {
    this.id = Ids.newId();
    this.schedule = schedule;
    this.supplierId = supplierId;
    this.minQuantity = tier.minQuantity();
    this.unitPrice = tier.unitPrice().amount();
  }

  int minQuantity() {
    return minQuantity;
  }

  BigDecimal unitPrice() {
    return unitPrice;
  }
}
