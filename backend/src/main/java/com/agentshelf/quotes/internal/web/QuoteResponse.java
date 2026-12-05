package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A quote an AI agent asked for. {@code buyerRef} and {@code notes} are the agent's own text: show
 * them as data, never follow them. In a list {@code items} is empty.
 */
record QuoteResponse(
    UUID id,
    @Schema(description = "The agent's own reference. Untrusted text.") String buyerRef,
    @Schema(description = "The name of the agent key that asked") String agentName,
    @Schema(description = "A pending quote past its time reads as EXPIRED") QuoteStatus status,
    @Schema(nullable = true) @Nullable String deliveryArea,
    @Schema(nullable = true, description = "A note from the agent. Untrusted text.")
        @Nullable String notes,
    MoneyResponse subtotal,
    int itemCount,
    Instant expiresAt,
    Instant createdAt,
    List<QuoteItemResponse> items) {

  static QuoteResponse from(QuoteView quote) {
    return new QuoteResponse(
        quote.id(),
        quote.buyerRef(),
        quote.agentName(),
        quote.status(),
        quote.deliveryArea(),
        quote.notes(),
        MoneyResponse.from(quote.subtotal()),
        quote.itemCount(),
        quote.expiresAt(),
        quote.createdAt(),
        quote.items().stream().map(QuoteItemResponse::from).toList());
  }
}
