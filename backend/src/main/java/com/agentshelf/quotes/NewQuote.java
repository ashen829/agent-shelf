package com.agentshelf.quotes;

import com.agentshelf.shared.Money;
import java.time.Instant;
import java.util.UUID;

/**
 * A pending quote nobody has been told about yet, for the notification digest. {@code agentName} is
 * the name the supplier gave the agent key, or "A marketplace buyer". Nothing the agent wrote is
 * included.
 */
public record NewQuote(
    UUID id, UUID supplierId, String agentName, Money subtotal, int itemCount, Instant createdAt) {}
