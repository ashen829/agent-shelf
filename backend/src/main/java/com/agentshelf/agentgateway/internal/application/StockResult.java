package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.catalog.ProductDetails;
import org.jspecify.annotations.Nullable;

/**
 * Whether the supplier has at least the asked quantity, and how many it has. A marketplace supplier
 * can hide quantities: {@code available} and {@code stockQty} are then missing, whatever was asked,
 * so the quantity can't be found by trying.
 */
public record StockResult(
    String productId,
    int quantity,
    @Nullable Boolean available,
    @Nullable Integer stockQty,
    boolean inStock) {

  static StockResult of(ProductDetails p, int asked, boolean quantitiesShown) {
    int stock = p.stockQty();
    return new StockResult(
        p.id().toString(),
        asked,
        quantitiesShown ? stock >= asked : null,
        quantitiesShown ? stock : null,
        stock > 0);
  }
}
