package com.agentshelf.catalog;

import java.util.List;
import java.util.UUID;

/**
 * A product and its variants (ADR 0040), in the order of what they differ in.
 *
 * @param fields labels of up to 3 fields the variants differ in; none: only their names tell them
 *     apart
 */
public record ProductVariants(List<String> fields, List<Variant> items) {

  public ProductVariants {
    fields = List.copyOf(fields);
    items = List.copyOf(items);
  }

  /** {@code values} has a text for each of the fields, empty where the variant has no value. */
  public record Variant(UUID id, String sku, String name, List<String> values) {

    public Variant {
      values = List.copyOf(values);
    }
  }
}
