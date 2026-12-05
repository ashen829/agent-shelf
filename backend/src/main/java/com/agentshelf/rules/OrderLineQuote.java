package com.agentshelf.rules;

import java.util.UUID;

/** One priced line of an {@link OrderQuote}. */
public record OrderLineQuote(UUID productId, String sku, PriceQuote price) {}
