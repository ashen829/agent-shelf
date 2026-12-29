package com.agentshelf.marketplace;

import java.time.Instant;
import java.util.UUID;

/**
 * A product a buyer keeps for later. The name is the one they saw; whether the product can still be
 * found is for the catalog to say.
 */
public record SavedProduct(UUID productId, String name, Instant savedAt) {}
