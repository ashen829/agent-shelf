package com.agentshelf.rules.internal.persistence;

import com.agentshelf.rules.internal.domain.TierSchedule;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Every query is scoped by supplier: another supplier's schedule is simply not found. */
public interface TierScheduleRepository extends JpaRepository<TierSchedule, UUID> {

  Optional<TierSchedule> findBySupplierIdAndProductId(UUID supplierId, UUID productId);

  /**
   * The schedules of these products, if they belong to one of the suppliers (index
   * tier_schedule_supplier_product_uk).
   */
  List<TierSchedule> findBySupplierIdInAndProductIdIn(
      Collection<UUID> supplierIds, Collection<UUID> productIds);

  /** Every schedule of one supplier (index tier_schedule_supplier_product_uk). */
  List<TierSchedule> findBySupplierId(UUID supplierId);

  /**
   * Which of these products have at least one quantity price (index
   * tier_schedule_supplier_product_uk).
   */
  @Query(
      """
      select s.productId from TierSchedule s
      where s.supplierId = :supplierId and s.productId in :productIds and s.tiers is not empty
      """)
  List<UUID> productIdsWithTiers(UUID supplierId, Collection<UUID> productIds);
}
