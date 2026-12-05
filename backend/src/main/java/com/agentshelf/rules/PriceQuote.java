package com.agentshelf.rules;

import com.agentshelf.shared.Money;
import org.jspecify.annotations.Nullable;

/**
 * What a quantity of one product costs. {@code tierMinQuantity} is the quantity price that applied,
 * or null when the base price did.
 */
public record PriceQuote(
    int quantity,
    Money unitPrice,
    Money total,
    @Nullable Integer tierMinQuantity,
    Money basePrice) {}
