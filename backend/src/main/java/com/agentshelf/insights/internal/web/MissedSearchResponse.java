package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A search that found nothing. */
record MissedSearchResponse(
    @Schema(description = "What agents searched for: untrusted text, its latest spelling")
        String query,
    long times,
    Instant lastAt) {

  static MissedSearchResponse from(InsightsReport.MissedSearch s) {
    return new MissedSearchResponse(s.query(), s.times(), s.lastAt());
  }
}
