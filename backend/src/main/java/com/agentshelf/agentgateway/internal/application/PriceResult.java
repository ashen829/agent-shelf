package com.agentshelf.agentgateway.internal.application;

import org.jspecify.annotations.Nullable;

/** What a quantity of one product costs after the supplier's rules. */
public record PriceResult(
    String productId,
    int quantity,
    PriceText unitPrice,
    PriceText total,
    PriceText basePrice,
    @Nullable Integer quantityPriceFrom,
    boolean limitedByMaxDiscount) {}
