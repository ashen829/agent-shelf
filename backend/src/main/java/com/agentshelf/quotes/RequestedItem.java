package com.agentshelf.quotes;

import java.util.UUID;

/** One line an agent asks a quote for: a product and how many units. No price: prices are ours. */
public record RequestedItem(UUID productId, int quantity) {}
