package com.agentshelf.enrichment.internal.application;

import com.agentshelf.enrichment.internal.domain.ProductSuggestion;
import com.agentshelf.enrichment.internal.domain.SuggestionField;
import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** Which of a job's suggestions to list or approve. Always one supplier and one job. */
public record SuggestionQuery(
    @Nullable SuggestionStatus status,
    @Nullable SuggestionField field,
    @Nullable BigDecimal minConfidence) {

  public static final SuggestionQuery ALL = new SuggestionQuery(null, null, null);

  Specification<ProductSuggestion> specification(UUID supplierId, UUID jobId) {
    return (root, query, cb) -> {
      List<Predicate> all = new ArrayList<>();
      all.add(cb.equal(root.get("supplierId"), supplierId));
      all.add(cb.equal(root.get("enrichmentJobId"), jobId));
      if (status != null) {
        all.add(cb.equal(root.get("status"), status));
      }
      if (field != null) {
        all.add(cb.equal(root.get("field"), field));
      }
      if (minConfidence != null) {
        all.add(cb.greaterThanOrEqualTo(root.<BigDecimal>get("confidence"), minConfidence));
      }
      return cb.and(all.toArray(Predicate[]::new));
    };
  }
}
