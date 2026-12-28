package com.agentshelf.catalog;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What to find among one supplier's active products. Everything is optional and combined with
 * "and".
 *
 * @param text every word must appear in the SKU, name, category or a short field value
 * @param category the category's name, ignoring case
 * @param maxPrice highest price for one unit
 * @param filters untrusted filters on the category's fields, by field key; they need a category and
 *     are checked against its template (ADR 0023)
 * @param near only products within a distance of a place
 */
public record CatalogSearch(
    @Nullable String text,
    @Nullable String category,
    @Nullable BigDecimal maxPrice,
    Map<String, @Nullable Object> filters,
    @Nullable Near near) {

  public CatalogSearch {
    // Not Map.copyOf: a null value must reach the filter check, which names the field.
    filters = Collections.unmodifiableMap(new LinkedHashMap<>(filters));
  }

  public static CatalogSearch text(String text) {
    return new CatalogSearch(text, null, null, Map.of(), null);
  }

  /** A circle on the earth: a point in degrees and a radius in kilometres. */
  public record Near(double latitude, double longitude, double radiusKm) {}
}
