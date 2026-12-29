package com.agentshelf.catalog;

import com.agentshelf.shared.Money;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One product in full, for other modules that show it. Never the entity itself. {@code minOrderQty}
 * is the smallest quantity the supplier sells, or null for no minimum.
 */
public record ProductDetails(
    UUID id,
    String sku,
    String name,
    @Nullable String description,
    @Nullable String category,
    @Nullable String unit,
    Money price,
    int stockQty,
    @Nullable Integer minOrderQty) {}
