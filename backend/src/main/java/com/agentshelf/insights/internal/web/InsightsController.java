package com.agentshelf.insights.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.insights.InsightsApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What AI buying agents did with the supplier's catalog, and how its quotes went. */
@RestController
@RequestMapping(path = "/api/v1/insights", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Insights", description = "What AI buying agents search for and how quotes go")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class InsightsController {

  /** Events are deleted after 90 days (ADR 0011), so a longer period would show nothing more. */
  static final int MAX_DAYS = 90;

  private final InsightsApi insights;
  private final IdentityApi identity;

  InsightsController(InsightsApi insights, IdentityApi identity) {
    this.insights = insights;
    this.identity = identity;
  }

  @Operation(
      operationId = "getInsights",
      summary = "Top searches, searches with no results, activity per agent and the approval rate")
  @ApiResponse(responseCode = "200", description = "The report for the last days")
  @GetMapping
  InsightsResponse get(@RequestParam(defaultValue = "30") @Min(1) @Max(MAX_DAYS) int days) {
    return InsightsResponse.from(insights.report(identity.currentUser().supplierId(), days));
  }
}
