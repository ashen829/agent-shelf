package com.agentshelf.agentgateway.internal.application;

import org.jspecify.annotations.Nullable;

/** One line of a quote request as an agent sends it: a product ID and a number of units. */
public record QuoteItemInput(@Nullable String productId, @Nullable Integer quantity) {}
