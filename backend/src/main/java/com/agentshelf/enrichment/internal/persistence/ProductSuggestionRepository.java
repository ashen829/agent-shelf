package com.agentshelf.enrichment.internal.persistence;

import com.agentshelf.enrichment.internal.domain.ProductSuggestion;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Every read is scoped by supplier. */
public interface ProductSuggestionRepository
    extends JpaRepository<ProductSuggestion, UUID>, JpaSpecificationExecutor<ProductSuggestion> {

  Optional<ProductSuggestion> findByIdAndSupplierId(UUID id, UUID supplierId);

  /** How many suggestions of a job are in each status (index product_suggestion_job_status_ix). */
  @Query(
      """
      select s.status, count(s) from ProductSuggestion s
      where s.supplierId = :supplierId and s.enrichmentJobId = :jobId group by s.status
      """)
  List<Object[]> countByStatus(UUID supplierId, UUID jobId);

  /** Removes a job's suggestions before saving them again (the job can run twice after a crash). */
  @Modifying
  @Query("delete from ProductSuggestion s where s.enrichmentJobId = :jobId")
  int deleteByEnrichmentJobId(UUID jobId);
}
