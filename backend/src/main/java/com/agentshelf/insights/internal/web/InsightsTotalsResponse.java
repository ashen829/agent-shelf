package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Counts for the whole period. */
record InsightsTotalsResponse(
    long calls,
    long searches,
    long searchesWithoutResults,
    @Schema(description = "Quotes asked for in the period") long quotes,
    long approved,
    long rejected,
    @Schema(description = "Offers the buyer didn't want") long declined,
    @Schema(description = "Includes pending quotes that ran out of time") long expired,
    long pending,
    @Schema(
            nullable = true,
            description =
                "Approved divided by approved, rejected and expired, in percent; null while no quote has ended")
        @Nullable Integer approvalPercent) {

  static InsightsTotalsResponse from(InsightsReport.Totals t) {
    return new InsightsTotalsResponse(
        t.calls(),
        t.searches(),
        t.searchesWithoutResults(),
        t.quotes(),
        t.approved(),
        t.rejected(),
        t.declined(),
        t.expired(),
        t.pending(),
        t.approvalPercent());
  }
}
