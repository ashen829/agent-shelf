package com.agentshelf.quotes;

import com.agentshelf.shared.Money;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A quote. In a list {@code items} is empty and {@code itemCount} says how many there are. {@code
 * status} is what the quote is now: a {@code PENDING} quote past {@code expiresAt} reads as {@code
 * EXPIRED}. {@code notes} and {@code buyerRef} are the agent's own text, to be shown as data only.
 */
public record QuoteView(
    UUID id,
    String buyerRef,
    String agentName,
    QuoteStatus status,
    @Nullable String deliveryArea,
    @Nullable String notes,
    Money subtotal,
    int itemCount,
    Instant expiresAt,
    Instant createdAt,
    List<QuoteItemView> items) {}
