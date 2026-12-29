package com.agentshelf.quotes;

import com.agentshelf.shared.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A quote. In a list {@code items} is empty and {@code itemCount} says how many there are. {@code
 * status} is what the quote is now: a {@code PENDING} quote past {@code expiresAt} reads as {@code
 * EXPIRED}. After a decision {@code supplierMessage} is the supplier's message (approved) or reason
 * (rejected), and {@code finalSubtotal} is the approved total, with the final lines in {@code
 * items}, both also set for an offer. {@code answeredAt} is when the buyer answered an offer, and
 * {@code canOffer} says whether the supplier can make one now. {@code notes} and {@code buyerRef}
 * are the agent's own text, to be shown as data only. {@code buyer} is set for marketplace quotes;
 * {@code pricesHidden} and {@code stockHidden} say what must not be told to the asker, prices only
 * until the approval. {@code belowMinimum} is for the supplier only.
 */
public record QuoteView(
    UUID id,
    UUID supplierId,
    long version,
    String buyerRef,
    String agentName,
    @Nullable QuoteBuyer buyer,
    boolean pricesHidden,
    boolean stockHidden,
    boolean belowMinimum,
    QuoteStatus status,
    @Nullable String deliveryArea,
    @Nullable String notes,
    Money subtotal,
    int itemCount,
    Instant expiresAt,
    Instant createdAt,
    @Nullable Instant decidedAt,
    @Nullable String supplierMessage,
    @Nullable Money finalSubtotal,
    @Nullable Instant answeredAt,
    boolean canOffer,
    List<QuoteItemView> items) {

  /** Whether buyer and supplier can write to each other now (ADR 0038). */
  public boolean messagesOpen() {
    return buyer != null && status.takesMessages();
  }
}
