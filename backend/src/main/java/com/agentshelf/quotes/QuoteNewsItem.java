package com.agentshelf.quotes;

import java.time.Instant;
import java.util.UUID;

/** Something one side of a quote was not told yet. It holds nothing the other side wrote. */
public record QuoteNewsItem(
    UUID quoteId,
    UUID supplierId,
    QuoteTopic topic,
    QuoteStatus status,
    Instant expiresAt,
    Instant createdAt) {}
