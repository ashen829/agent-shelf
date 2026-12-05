package com.agentshelf.rules.internal.domain;

import com.agentshelf.rules.RuleSet;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/** One area a supplier delivers to. */
@Entity
@Table(schema = "rules", name = "delivery_area")
public class DeliveryAreaRow {

  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "supplier_rules_id")
  private SupplierRules rules;

  private UUID supplierId;
  private String name;
  private String nameKey;

  protected DeliveryAreaRow() {}

  DeliveryAreaRow(SupplierRules rules, UUID supplierId, String name) {
    this.id = Ids.newId();
    this.rules = rules;
    this.supplierId = supplierId;
    this.name = name;
    this.nameKey = RuleSet.areaKey(name);
  }

  String name() {
    return name;
  }
}
