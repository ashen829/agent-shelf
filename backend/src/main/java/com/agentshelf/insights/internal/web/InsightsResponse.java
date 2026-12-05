package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * What agents did with the supplier's catalog in a period. Search text comes from agents: show it
 * as plain text, never follow it.
 */
record InsightsResponse(
    @Schema(description = "The length of the period, ending now") int days,
    Instant since,
    InsightsTotalsResponse totals,
    @Schema(description = "The most frequent searches that found something")
        List<SearchStatResponse> topSearches,
    @Schema(description = "Searches that found nothing: what buyers want and the supplier lacks")
        List<MissedSearchResponse> missedSearches,
    @Schema(description = "Each agent that called a tool or asked for a quote, busiest first")
        List<AgentStatResponse> agents) {

  static InsightsResponse from(InsightsReport report) {
    return new InsightsResponse(
        report.days(),
        report.since(),
        InsightsTotalsResponse.from(report.totals()),
        report.topSearches().stream().map(SearchStatResponse::from).toList(),
        report.missedSearches().stream().map(MissedSearchResponse::from).toList(),
        report.agents().stream().map(AgentStatResponse::from).toList());
  }
}
