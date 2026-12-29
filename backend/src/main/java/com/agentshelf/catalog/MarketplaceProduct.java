package com.agentshelf.catalog;

import com.agentshelf.shared.Money;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One product in a marketplace search. {@code price} is missing when its supplier gives prices by
 * quote only; {@code distanceKm} is set only when the search was near a place.
 */
public record MarketplaceProduct(
    UUID supplierId,
    UUID id,
    String sku,
    String name,
    @Nullable String category,
    @Nullable String unit,
    @Nullable Money price,
    boolean inStock,
    @Nullable Integer minOrderQty,
    @Nullable Double distanceKm) {}
