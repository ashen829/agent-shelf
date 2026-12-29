package com.agentshelf.catalog;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One product in full with its custom field values and location, and its variants if it has any.
 * Never the entity itself.
 */
public record ProductProfile(
    ProductDetails details,
    List<FieldValue> fields,
    @Nullable ProductVariants variants,
    @Nullable Location location) {

  public ProductProfile {
    fields = List.copyOf(fields);
  }

  /**
   * A value of one of the category's fields, in template order. {@code value} is text (numbers as
   * plain decimal text, dates as 2025-03-31), a boolean, or a list of text for several choices.
   */
  public record FieldValue(
      String key, String label, String type, @Nullable String unit, Object value) {}

  /** Where the product is: a place name and coordinates in degrees. */
  public record Location(String name, BigDecimal latitude, BigDecimal longitude) {}
}
