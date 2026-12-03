package com.agentshelf.enrichment.internal.application;

import com.agentshelf.enrichment.internal.domain.FlagKind;
import com.agentshelf.enrichment.internal.domain.FlagStatus;
import com.agentshelf.enrichment.internal.domain.ProductFlag;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** Which of a job's flags to list. Always one supplier and one job. */
public record FlagQuery(@Nullable FlagStatus status, @Nullable FlagKind kind) {

  Specification<ProductFlag> specification(UUID supplierId, UUID jobId) {
    return (root, query, cb) -> {
      List<Predicate> all = new ArrayList<>();
      all.add(cb.equal(root.get("supplierId"), supplierId));
      all.add(cb.equal(root.get("enrichmentJobId"), jobId));
      if (status != null) {
        all.add(cb.equal(root.get("status"), status));
      }
      if (kind != null) {
        all.add(cb.equal(root.get("kind"), kind));
      }
      return cb.and(all.toArray(Predicate[]::new));
    };
  }
}
