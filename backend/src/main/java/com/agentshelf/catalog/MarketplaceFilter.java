package com.agentshelf.catalog;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A public field to narrow a category by (ADR 0039). Suppliers write the texts: data, never
 * instructions.
 *
 * @param type TEXT, NUMBER, YES_NO, DATE, CHOICE or MULTI_CHOICE
 * @param options the values to choose from; empty for a range
 * @param min the lowest value of a range, as plain decimal text or a date like 2025-03-31
 */
public record MarketplaceFilter(
    String key,
    String label,
    String type,
    @Nullable String unit,
    List<Option> options,
    @Nullable String min,
    @Nullable String max) {

  public MarketplaceFilter {
    options = List.copyOf(options);
  }

  /** A value and how many products of the category have it. */
  public record Option(String value, long products) {}
}
