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
    @Schema(description = "Send this back when deciding, to detect a lost update") long version,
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
    @Schema(nullable = true) @Nullable Instant decidedAt,
    @Schema(nullable = true, description = "The supplier's message (approved) or reason (rejected)")
        @Nullable String supplierMessage,
    @Schema(nullable = true, description = "The approved total")
        @Nullable MoneyResponse finalSubtotal,
    List<QuoteItemResponse> items) {

  static QuoteResponse from(QuoteView quote) {
    return new QuoteResponse(
        quote.id(),
        quote.version(),
        quote.buyerRef(),
        quote.agentName(),
        quote.status(),
        quote.deliveryArea(),
        quote.notes(),
        MoneyResponse.from(quote.subtotal()),
        quote.itemCount(),
        quote.expiresAt(),
        quote.createdAt(),
        quote.decidedAt(),
        quote.supplierMessage(),
        quote.finalSubtotal() == null ? null : MoneyResponse.from(quote.finalSubtotal()),
        quote.items().stream().map(QuoteItemResponse::from).toList());
  }
}
