package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import java.util.Map;

/** How many of a job's suggestions are in each status. */
record StatusCounts(long pending, long approved, long rejected, long outdated) {

  static StatusCounts from(Map<SuggestionStatus, Long> counts) {
    return new StatusCounts(
        counts.getOrDefault(SuggestionStatus.PENDING, 0L),
        counts.getOrDefault(SuggestionStatus.APPROVED, 0L),
        counts.getOrDefault(SuggestionStatus.REJECTED, 0L),
        counts.getOrDefault(SuggestionStatus.OUTDATED, 0L));
  }
}
