package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.domain.FlagStatus;
import java.util.Map;

/** How many of a job's flags are open or dismissed. */
record FlagCounts(long open, long dismissed) {

  static FlagCounts from(Map<FlagStatus, Long> counts) {
    return new FlagCounts(
        counts.getOrDefault(FlagStatus.OPEN, 0L), counts.getOrDefault(FlagStatus.DISMISSED, 0L));
  }
}
