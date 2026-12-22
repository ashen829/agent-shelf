package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.domain.ProductStatus;
import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What to find: free text (every word must appear in the SKU, name or category), and optional
 * filters, also on custom field values ({@link AttributeFilters}). {@code maxPrice} is compared
 * with the price for one unit. The text is untrusted input; it is only ever used as a bound
 * parameter.
 */
public record ProductQuery(
    ProductStatus status,
    @Nullable String text,
    @Nullable String category,
    @Nullable StockFilter stock,
    @Nullable BigDecimal maxPrice,
    ProductSort sort,
    List<AttributeFilter> filters) {

  public ProductQuery {
    filters = List.copyOf(filters);
  }

  /** A query without filters on custom field values. */
  public ProductQuery(
      ProductStatus status,
      @Nullable String text,
      @Nullable String category,
      @Nullable StockFilter stock,
      @Nullable BigDecimal maxPrice,
      ProductSort sort) {
    this(status, text, category, stock, maxPrice, sort, List.of());
  }

  public ProductQuery withFilters(List<AttributeFilter> attributeFilters) {
    return new ProductQuery(status, text, category, stock, maxPrice, sort, attributeFilters);
  }

  public static ProductQuery all(ProductStatus status, ProductSort sort) {
    return new ProductQuery(status, null, null, null, null, sort);
  }
}
