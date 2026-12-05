package com.agentshelf.quotes.internal.web;

import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The supplier's quote inbox: read quotes, approve them (with changes) or reject them. */
@RestController
@RequestMapping(path = "/api/v1/quotes", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Quotes", description = "Quotes that AI buying agents asked the supplier for")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class QuoteController {

  private final QuotesApi quotes;
  private final IdentityApi identity;

  QuoteController(QuotesApi quotes, IdentityApi identity) {
    this.quotes = quotes;
    this.identity = identity;
  }

  @Operation(operationId = "listQuotes", summary = "The supplier's quotes, newest first")
  @ApiResponse(responseCode = "200", description = "A page of quotes, without their lines")
  @GetMapping
  QuotePage list(
      @RequestParam(required = false) @Nullable QuoteStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return QuotePage.from(quotes.quotesOf(identity.currentUser().supplierId(), status, page, size));
  }

  @Operation(operationId = "getQuote", summary = "One quote with its lines")
  @ApiResponse(responseCode = "200", description = "The quote")
  @ApiResponse(
      responseCode = "404",
      description = "No such quote for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/{id}")
  QuoteResponse get(@PathVariable UUID id) {
    return QuoteResponse.from(quotes.quoteOf(identity.currentUser().supplierId(), id));
  }

  @Operation(
      operationId = "approveQuote",
      summary = "Approve a pending quote, with the supplier's quantities and prices")
  @ApiResponse(responseCode = "200", description = "The approved quote")
  @ApiResponse(
      responseCode = "404",
      description = "No such quote for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The quote changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The quote is not pending any more, or the lines are not acceptable",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping(path = "/{id}/approve", consumes = MediaType.APPLICATION_JSON_VALUE)
  QuoteResponse approve(@PathVariable UUID id, @Valid @RequestBody ApproveQuoteRequest request) {
    CurrentUser user = identity.currentUser();
    return QuoteResponse.from(
        quotes.approve(
            user.supplierId(),
            user.userId(),
            id,
            request.version(),
            request.decisions(),
            request.message()));
  }

  @Operation(operationId = "rejectQuote", summary = "Reject a pending quote, with a reason")
  @ApiResponse(responseCode = "200", description = "The rejected quote")
  @ApiResponse(
      responseCode = "404",
      description = "No such quote for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The quote changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The quote is not pending any more",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping(path = "/{id}/reject", consumes = MediaType.APPLICATION_JSON_VALUE)
  QuoteResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectQuoteRequest request) {
    CurrentUser user = identity.currentUser();
    return QuoteResponse.from(
        quotes.reject(user.supplierId(), user.userId(), id, request.version(), request.reason()));
  }
}
