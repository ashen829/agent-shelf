package com.agentshelf.catalog;

import com.agentshelf.shared.Money;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A product's price with the category and unit it is compared in, and the smallest quantity sold
 * (null: no minimum). Never the entity itself.
 */
public record ProductPrice(
    UUID id,
    String sku,
    @Nullable String category,
    @Nullable String unit,
    Money price,
    @Nullable Integer minOrderQty) {}
