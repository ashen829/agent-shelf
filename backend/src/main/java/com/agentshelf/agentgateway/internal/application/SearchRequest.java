package com.agentshelf.agentgateway.internal.application;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** What an agent asked {@code search_products} for, exactly as sent: untrusted and unchecked. */
public record SearchRequest(
    @Nullable String query,
    @Nullable String category,
    @Nullable String maxPrice,
    @Nullable String currency,
    @Nullable Map<String, @Nullable Object> filters,
    @Nullable Double latitude,
    @Nullable Double longitude,
    @Nullable Double radiusKm,
    @Nullable String supplierId,
    @Nullable Integer page,
    @Nullable Integer size) {

  /** Only the first choices of a list are described: enough for insights, and bounded. */
  private static final int SHOWN_CHOICES = 10;

  public boolean nearPlace() {
    return latitude != null || longitude != null || radiusKm != null;
  }

  /** The filters in words, for the supplier's insights: "Diesel", "2018 to 2022", "at least 5". */
  public Map<String, String> describedFilters() {
    Map<String, String> described = new LinkedHashMap<>();
    if (filters != null) {
      filters.entrySet().stream()
          .limit(10)
          .forEach(f -> described.put(f.getKey(), describe(f.getValue())));
    }
    return described;
  }

  private static String describe(@Nullable Object value) {
    return switch (value) {
      case null -> "";
      case Boolean b -> b ? "yes" : "no";
      case Collection<?> items ->
          items.stream()
              .limit(SHOWN_CHOICES)
              .map(String::valueOf)
              .collect(Collectors.joining(" or "));
      case Map<?, ?> range -> {
        Object min = range.get("min");
        Object max = range.get("max");
        if (min != null && max != null) {
          yield min + " to " + max;
        }
        yield min != null ? "at least " + min : max != null ? "at most " + max : "";
      }
      default -> String.valueOf(value);
    };
  }
}
