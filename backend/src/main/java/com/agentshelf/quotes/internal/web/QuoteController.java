package com.agentshelf.quotes.internal.web;

import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.quotes.QuoteConversations;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteView;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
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
  private final QuoteConversations conversations;
  private final IdentityApi identity;

  QuoteController(QuotesApi quotes, QuoteConversations conversations, IdentityApi identity) {
    this.quotes = quotes;
    this.conversations = conversations;
    this.identity = identity;
  }

  @Operation(operationId = "listQuotes", summary = "The supplier's quotes, newest first")
  @ApiResponse(responseCode = "200", description = "A page of quotes, without their lines")
  @GetMapping
  QuotePage list(
      @RequestParam(required = false) @Nullable QuoteStatus status,
      @Parameter(description = "Only quotes with messages nobody read; status is then ignored")
          @RequestParam(defaultValue = "false")
          boolean unread,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    UUID supplierId = identity.currentUser().supplierId();
    Page<QuoteView> found =
        unread
            ? quotes.quotesWithUnreadMessages(supplierId, page, size)
            : quotes.quotesOf(supplierId, status, page, size);
    return QuotePage.from(
        found,
        conversations.unread(
            QuoteParty.supplier(supplierId), found.stream().map(QuoteView::id).toList()));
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
    return response(quotes.quoteOf(identity.currentUser().supplierId(), id));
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
    return response(
        quotes.approve(
            user.supplierId(),
            user.userId(),
            id,
            request.version(),
            request.decisions(),
            request.message()));
  }

  @Operation(
      operationId = "rejectQuote",
      summary = "Reject an open quote, or withdraw your offer, with a reason")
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
    return response(
        quotes.reject(user.supplierId(), user.userId(), id, request.version(), request.reason()));
  }

  @Operation(
      operationId = "offerQuote",
      summary = "Offer a marketplace buyer other quantities or prices, or replace the open offer")
  @ApiResponse(responseCode = "200", description = "The quote with the offer the buyer answers")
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
      description = "The quote is closed, or the offer is not acceptable",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping(path = "/{id}/offer", consumes = MediaType.APPLICATION_JSON_VALUE)
  QuoteResponse offer(@PathVariable UUID id, @Valid @RequestBody ApproveQuoteRequest request) {
    CurrentUser user = identity.currentUser();
    return response(
        quotes.offer(
            user.supplierId(),
            user.userId(),
            id,
            request.version(),
            request.decisions(),
            request.message()));
  }

  @Operation(operationId = "listQuoteMessages", summary = "The messages on a quote, newest first")
  @ApiResponse(responseCode = "200", description = "A page of messages")
  @ApiResponse(
      responseCode = "404",
      description = "No such quote for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/{id}/messages")
  QuoteMessagePage messages(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page,
      @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size) {
    return QuoteMessagePage.from(conversations.messages(me(), id, page, size));
  }

  @Operation(operationId = "writeQuoteMessage", summary = "Write to the marketplace buyer")
  @ApiResponse(responseCode = "201", description = "The message")
  @ApiResponse(
      responseCode = "404",
      description = "No such quote for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The quote is closed, or there are too many messages",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping(path = "/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  QuoteMessageResponse write(
      @PathVariable UUID id, @Valid @RequestBody QuoteMessageRequest request) {
    CurrentUser user = identity.currentUser();
    return QuoteMessageResponse.from(
        conversations.write(
            QuoteParty.supplier(user.supplierId()), user.userId(), id, request.text()));
  }

  @Operation(
      operationId = "markQuoteSeen",
      summary = "The supplier opened the quote: its messages count as read")
  @ApiResponse(responseCode = "204", description = "Nothing is unread")
  @ApiResponse(
      responseCode = "404",
      description = "No such quote for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/seen")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void seen(@PathVariable UUID id) {
    conversations.markSeen(me(), id);
  }

  private QuoteParty me() {
    return QuoteParty.supplier(identity.currentUser().supplierId());
  }

  private QuoteResponse response(QuoteView quote) {
    return QuoteResponse.from(
        quote,
        conversations
            .unread(QuoteParty.supplier(quote.supplierId()), List.of(quote.id()))
            .getOrDefault(quote.id(), 0));
  }
}
