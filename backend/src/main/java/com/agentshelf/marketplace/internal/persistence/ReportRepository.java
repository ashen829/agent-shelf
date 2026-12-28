package com.agentshelf.marketplace.internal.persistence;

import com.agentshelf.marketplace.internal.domain.Report;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Buyers write reports and staff read them. Suppliers never do. */
public interface ReportRepository extends JpaRepository<Report, UUID> {

  /** Index report_open_uk. */
  @Query(
      "select count(r) > 0 from Report r where r.buyerId = :buyerId and r.supplierId = :supplierId"
          + " and r.productId is not distinct from :productId and r.closedAt is null")
  boolean isOpen(UUID buyerId, UUID supplierId, @Nullable UUID productId);

  /** Index report_buyer_ix. */
  long countByBuyerIdAndCreatedAtAfter(UUID buyerId, Instant after);

  /** Index report_open_ix. */
  Page<Report> findByClosedAtIsNullOrderByCreatedAtAscIdAsc(Pageable page);

  /** Index report_closed_ix. */
  Page<Report> findByClosedAtIsNotNullOrderByClosedAtDescIdAsc(Pageable page);
}
