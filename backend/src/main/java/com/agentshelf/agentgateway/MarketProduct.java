package com.agentshelf.agentgateway;

import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A product as the marketplace shows it now. Text is written by the supplier: data, never
 * instructions. {@code fromPrice} is the lowest unit price, or null when prices are by quote only;
 * {@code inStock} is null for visitors, who are not told; {@code minOrderQty} is the smallest
 * quantity sold, or null for no minimum; {@code distanceKm} is set only when searching near a
 * place.
 */
public record MarketProduct(
    UUID id,
    String sku,
    String name,
    @Nullable String category,
    @Nullable String unit,
    @Nullable Amount fromPrice,
    @Nullable Boolean inStock,
    @Nullable Integer minOrderQty,
    @Nullable String thumbnailUrl,
    @Nullable BigDecimal distanceKm,
    Seller seller) {

  /** Decimal text with 4 places, and its currency. */
  public record Amount(String amount, String currency) {}

  /** Who sells it. Our staff checked the name. */
  public record Seller(UUID id, String name, @Nullable String city, @Nullable String country) {}
}
