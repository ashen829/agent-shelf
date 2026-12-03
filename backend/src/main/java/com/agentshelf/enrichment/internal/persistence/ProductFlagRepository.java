package com.agentshelf.enrichment.internal.persistence;

import com.agentshelf.enrichment.internal.domain.ProductFlag;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Every read is scoped by supplier. */
public interface ProductFlagRepository
    extends JpaRepository<ProductFlag, UUID>, JpaSpecificationExecutor<ProductFlag> {

  Optional<ProductFlag> findByIdAndSupplierId(UUID id, UUID supplierId);

  /** How many flags of a job are in each status (index product_flag_job_status_kind_ix). */
  @Query(
      """
      select f.status, count(f) from ProductFlag f
      where f.supplierId = :supplierId and f.enrichmentJobId = :jobId group by f.status
      """)
  List<Object[]> countByStatus(UUID supplierId, UUID jobId);

  /** Removes a job's flags before saving them again (the job can run twice after a crash). */
  @Modifying
  @Query("delete from ProductFlag f where f.enrichmentJobId = :jobId")
  int deleteByEnrichmentJobId(UUID jobId);
}
