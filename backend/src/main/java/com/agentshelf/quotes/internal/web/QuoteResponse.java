package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteBuyer;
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
    @Schema(description = "The name of the agent key, or of the marketplace buyer's assistant")
        String agentName,
    @Schema(nullable = true, description = "Who asks, for a quote from the marketplace")
        @Nullable BuyerResponse buyer,
    @Schema(description = "True when the buyer sees no price until you approve")
        boolean pricesHidden,
    @Schema(
            description =
                "The order is below your minimum. The buyer isn't told: with hidden prices"
                    + " it would give your price away")
        boolean belowMinimum,
    @Schema(description = "A pending quote past its time reads as EXPIRED") QuoteStatus status,
    @Schema(nullable = true) @Nullable String deliveryArea,
    @Schema(nullable = true, description = "A note from the agent. Untrusted text.")
        @Nullable String notes,
    MoneyResponse subtotal,
    int itemCount,
    Instant expiresAt,
    Instant createdAt,
    @Schema(nullable = true) @Nullable Instant decidedAt,
    @Schema(nullable = true, description = "The supplier's message (approved, offered) or reason")
        @Nullable String supplierMessage,
    @Schema(nullable = true, description = "The approved or offered total")
        @Nullable MoneyResponse finalSubtotal,
    @Schema(nullable = true, description = "When the buyer accepted or declined your offer")
        @Nullable Instant answeredAt,
    @Schema(description = "Whether you can offer the buyer other terms now") boolean canOffer,
    @Schema(description = "Whether you and the buyer can write to each other now")
        boolean messagesOpen,
    @Schema(description = "Messages of the buyer that nobody read") int unreadMessages,
    List<QuoteItemResponse> items) {

  static QuoteResponse from(QuoteView quote, int unreadMessages) {
    return new QuoteResponse(
        quote.id(),
        quote.version(),
        quote.buyerRef(),
        quote.agentName(),
        quote.buyer() == null ? null : BuyerResponse.from(quote.buyer()),
        quote.pricesHidden(),
        quote.belowMinimum(),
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
        quote.answeredAt(),
        quote.canOffer(),
        quote.messagesOpen(),
        unreadMessages,
        quote.items().stream().map(QuoteItemResponse::from).toList());
  }

  /** The buyer's own words, and an email address they confirmed. Show them as data. */
  @Schema(name = "QuoteBuyerResponse")
  record BuyerResponse(
      String companyName,
      String contactName,
      @Schema(description = "ISO 3166-1 code", example = "LK") String country,
      String email) {

    static BuyerResponse from(QuoteBuyer buyer) {
      return new BuyerResponse(
          buyer.companyName(), buyer.contactName(), buyer.country(), buyer.email());
    }
  }
}
