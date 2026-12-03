package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.application.EnrichmentService;
import com.agentshelf.enrichment.internal.application.FlagQuery;
import com.agentshelf.enrichment.internal.application.FlagService;
import com.agentshelf.enrichment.internal.application.SuggestionQuery;
import com.agentshelf.enrichment.internal.application.SuggestionReviewService;
import com.agentshelf.enrichment.internal.domain.FlagKind;
import com.agentshelf.enrichment.internal.domain.FlagStatus;
import com.agentshelf.enrichment.internal.domain.SuggestionField;
import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/enrichment", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "AI suggestions", description = "AI cleanup of the catalog, run in the background")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class EnrichmentController {

  private final EnrichmentService enrichment;
  private final SuggestionReviewService review;
  private final FlagService flagService;
  private final IdentityApi identity;

  EnrichmentController(
      EnrichmentService enrichment,
      SuggestionReviewService review,
      FlagService flagService,
      IdentityApi identity) {
    this.enrichment = enrichment;
    this.review = review;
    this.flagService = flagService;
    this.identity = identity;
  }

  @Operation(
      operationId = "getEnrichmentOverview",
      summary = "Whether AI suggestions are available, and the latest job")
  @ApiResponse(responseCode = "200", description = "The overview")
  @GetMapping
  EnrichmentOverview overview() {
    return new EnrichmentOverview(
        enrichment.enabled(),
        enrichment.latest(user()).map(EnrichmentJobResponse::from).orElse(null));
  }

  @Operation(
      operationId = "startEnrichment",
      summary = "Ask AI to suggest fixes for the active products (runs in the background)")
  @ApiResponse(responseCode = "202", description = "Queued")
  @ApiResponse(
      responseCode = "409",
      description = "A job is already running for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "AI suggestions are not switched on",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/jobs")
  @ResponseStatus(HttpStatus.ACCEPTED)
  EnrichmentJobResponse start() {
    return EnrichmentJobResponse.from(enrichment.start(user()));
  }

  @Operation(operationId = "listEnrichmentJobs", summary = "AI suggestion jobs, newest first")
  @ApiResponse(responseCode = "200", description = "A page of jobs")
  @GetMapping("/jobs")
  EnrichmentJobPage list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return EnrichmentJobPage.from(enrichment.list(user(), page, size));
  }

  @Operation(operationId = "getEnrichmentJob", summary = "Status and results of one job")
  @ApiResponse(responseCode = "200", description = "The job")
  @ApiResponse(
      responseCode = "404",
      description = "No such job for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/jobs/{id}")
  EnrichmentJobResponse get(@PathVariable UUID id) {
    return EnrichmentJobResponse.from(enrichment.get(user(), id));
  }

  @Operation(
      operationId = "listEnrichmentSuggestions",
      summary = "One job's suggestions, grouped by product")
  @ApiResponse(responseCode = "200", description = "A page of suggestions")
  @ApiResponse(
      responseCode = "404",
      description = "No such job for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/jobs/{id}/suggestions")
  SuggestionPage suggestions(
      @PathVariable UUID id,
      @RequestParam(required = false) @Nullable SuggestionStatus status,
      @RequestParam(required = false) @Nullable SuggestionField field,
      @RequestParam(required = false) @DecimalMin("0") @DecimalMax("1")
          @Nullable BigDecimal minConfidence,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
    CurrentUser user = user();
    return SuggestionPage.from(
        enrichment.suggestions(
            user, id, new SuggestionQuery(status, field, minConfidence), page, size),
        enrichment.statusCounts(user, id));
  }

  @Operation(
      operationId = "approveEnrichmentSuggestion",
      summary = "Approve a suggestion: the product changes, unless it changed since")
  @ApiResponse(
      responseCode = "200",
      description = "APPROVED, or OUTDATED when the product no longer fits and was left alone")
  @ApiResponse(
      responseCode = "404",
      description = "No such suggestion for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Already reviewed",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/suggestions/{id}/approve")
  SuggestionResponse approve(@PathVariable UUID id) {
    return SuggestionResponse.from(review.approve(user(), id));
  }

  @Operation(
      operationId = "rejectEnrichmentSuggestion",
      summary = "Reject a suggestion: nothing changes")
  @ApiResponse(responseCode = "200", description = "Rejected")
  @ApiResponse(
      responseCode = "404",
      description = "No such suggestion for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Already reviewed",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/suggestions/{id}/reject")
  SuggestionResponse reject(@PathVariable UUID id) {
    return SuggestionResponse.from(review.reject(user(), id));
  }

  @Operation(
      operationId = "approveAllEnrichmentSuggestions",
      summary = "Approve up to 500 pending suggestions of a job; ask again while some remain")
  @ApiResponse(responseCode = "200", description = "What was done, and how many remain")
  @ApiResponse(
      responseCode = "404",
      description = "No such job for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/jobs/{id}/suggestions/approve-all")
  ApproveAllResponse approveAll(
      @PathVariable UUID id,
      @Valid @RequestBody(required = false) @Nullable ApproveAllRequest body) {
    SuggestionQuery filter =
        body == null
            ? SuggestionQuery.ALL
            : new SuggestionQuery(null, body.field(), body.minConfidence());
    return ApproveAllResponse.from(review.approveAll(user(), id, filter));
  }

  @Operation(
      operationId = "listEnrichmentFlags",
      summary = "One job's flags: possible duplicates and odd prices")
  @ApiResponse(responseCode = "200", description = "A page of flags")
  @ApiResponse(
      responseCode = "404",
      description = "No such job for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/jobs/{id}/flags")
  FlagPage flags(
      @PathVariable UUID id,
      @RequestParam(required = false) @Nullable FlagStatus status,
      @RequestParam(required = false) @Nullable FlagKind kind,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
    CurrentUser user = user();
    return FlagPage.from(
        flagService.list(user, id, new FlagQuery(status, kind), page, size),
        flagService.statusCounts(user, id));
  }

  @Operation(
      operationId = "dismissEnrichmentFlag",
      summary = "Dismiss a flag: the supplier says it is fine")
  @ApiResponse(responseCode = "200", description = "Dismissed")
  @ApiResponse(
      responseCode = "404",
      description = "No such flag for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Already dismissed",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/flags/{id}/dismiss")
  FlagResponse dismiss(@PathVariable UUID id) {
    return FlagResponse.from(flagService.dismiss(user(), id));
  }

  private CurrentUser user() {
    return identity.currentUser();
  }
}
