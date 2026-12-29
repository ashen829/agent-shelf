package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** One search, grouped ignoring case and extra spaces. */
record SearchStatResponse(
    SearchTermsResponse terms,
    long times,
    @Schema(description = "Average number of products found, to one decimal") double averageResults,
    Instant lastAt) {

  static SearchStatResponse from(InsightsReport.SearchStat s) {
    return new SearchStatResponse(
        SearchTermsResponse.from(s.terms()),
        s.times(),
        Math.round(s.averageResults() * 10) / 10.0,
        s.lastAt());
  }
}
