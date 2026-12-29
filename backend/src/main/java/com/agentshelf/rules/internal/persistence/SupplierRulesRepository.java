package com.agentshelf.rules.internal.persistence;

import com.agentshelf.rules.internal.domain.SupplierRules;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Scoped by supplier: one row per supplier (index supplier_rules_supplier_uk). */
public interface SupplierRulesRepository extends JpaRepository<SupplierRules, UUID> {

  Optional<SupplierRules> findBySupplierId(UUID supplierId);

  /** For the marketplace. */
  List<SupplierRules> findBySupplierIdIn(Collection<UUID> supplierIds);
}
