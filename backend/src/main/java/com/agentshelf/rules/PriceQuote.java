package com.agentshelf.rules;

import com.agentshelf.shared.Money;
import org.jspecify.annotations.Nullable;

/**
 * What a quantity of one product costs. {@code tierMinQuantity} is the quantity price that applied,
 * or null when the base price did. {@code limitedByMaxDiscount} is true when the price was raised
 * to the supplier's lowest allowed price (their maximum discount).
 */
public record PriceQuote(
    int quantity,
    Money unitPrice,
    Money total,
    @Nullable Integer tierMinQuantity,
    Money basePrice,
    boolean limitedByMaxDiscount) {}
