package com.agentshelf.agentgateway.internal.application;

import org.jspecify.annotations.Nullable;

/**
 * A line of an earlier quote, to ask for again. {@code product} is how a search shows it now; null
 * when buyers can no longer find it.
 */
public record RepeatItem(
    String productId, String name, int quantity, @Nullable ProductHit product) {}
