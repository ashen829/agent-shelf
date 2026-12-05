package com.agentshelf.quotes.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The supplier's quote inbox. Read-only for now: approving comes next (ADR 0012). */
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
}
