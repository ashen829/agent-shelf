package com.agentshelf.insights.internal.web;

import com.agentshelf.insights.InsightsReport;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One agent's activity in the period. */
record AgentStatResponse(
    UUID agentId,
    @Schema(description = "The name the supplier gave the agent key") String agentName,
    long calls,
    long searches,
    @Schema(description = "Calls that were refused or found nothing to read") long refusedCalls,
    long quotes,
    long approved,
    long rejected,
    @Schema(description = "Offers the buyer didn't want") long declined,
    long expired,
    long pending,
    @Schema(nullable = true, description = "As in the totals") @Nullable Integer approvalPercent) {

  static AgentStatResponse from(InsightsReport.AgentStat a) {
    return new AgentStatResponse(
        a.agentId(),
        a.agentName(),
        a.calls(),
        a.searches(),
        a.refusedCalls(),
        a.quotes(),
        a.approved(),
        a.rejected(),
        a.declined(),
        a.expired(),
        a.pending(),
        a.approvalPercent());
  }
}
