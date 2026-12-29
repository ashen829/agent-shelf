package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import java.time.Instant;

/** A search that found nothing. */
record MissedSearchResponse(SearchTermsResponse terms, long times, Instant lastAt) {

  static MissedSearchResponse from(InsightsReport.MissedSearch s) {
    return new MissedSearchResponse(SearchTermsResponse.from(s.terms()), s.times(), s.lastAt());
  }
}
