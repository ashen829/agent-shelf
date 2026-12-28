package com.agentshelf.marketplace.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.internal.application.ReportService;
import com.agentshelf.marketplace.internal.web.ReportDtos.CloseReportRequest;
import com.agentshelf.marketplace.internal.web.ReportDtos.ReportPage;
import com.agentshelf.marketplace.internal.web.ReportDtos.ReportResponse;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Every method asks for the current admin first: it fails for anyone else. */
@RestController
@RequestMapping(path = "/api/v1/admin/reports", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Reports", description = "What buyers reported about suppliers (ADR 0029)")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "403",
    description = "Not a platform admin",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class ReportController {

  private final ReportService reports;
  private final IdentityApi identity;

  ReportController(ReportService reports, IdentityApi identity) {
    this.reports = reports;
    this.identity = identity;
  }

  @Operation(
      operationId = "listReports",
      summary = "One page of reports: open ones oldest first, closed ones newest first")
  @ApiResponse(responseCode = "200", description = "A page of reports")
  @GetMapping
  ReportPage list(
      @RequestParam(defaultValue = "false") boolean closed,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
    identity.currentAdmin();
    return ReportPage.from(reports.page(closed, page, size));
  }

  @Operation(operationId = "closeReport", summary = "Mark a report as handled")
  @ApiResponse(responseCode = "200", description = "The report now")
  @ApiResponse(
      responseCode = "404",
      description = "No such report",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The report changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "Already closed",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/close")
  ReportResponse close(@PathVariable UUID id, @Valid @RequestBody CloseReportRequest body) {
    return ReportResponse.from(
        reports.close(
            identity.currentAdmin(), id, body.version(), body.note().strip(), Instant.now()));
  }
}
