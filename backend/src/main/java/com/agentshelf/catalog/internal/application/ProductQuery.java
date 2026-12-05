package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.domain.ProductStatus;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What to find: free text (every word must appear in the SKU, name or category), and optional
 * filters. {@code maxPrice} is compared with the price for one unit. The text is untrusted input;
 * it is only ever used as a bound parameter.
 */
public record ProductQuery(
    ProductStatus status,
    @Nullable String text,
    @Nullable String category,
    @Nullable StockFilter stock,
    @Nullable BigDecimal maxPrice,
    ProductSort sort) {

  public static ProductQuery all(ProductStatus status, ProductSort sort) {
    return new ProductQuery(status, null, null, null, null, sort);
  }
}
