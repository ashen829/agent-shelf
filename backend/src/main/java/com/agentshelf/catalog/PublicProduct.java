package com.agentshelf.catalog;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What anyone may see of a product in the marketplace (ADR 0027): never a price, stock or location,
 * which the supplier may hide, and only the custom fields the supplier made public.
 */
public record PublicProduct(
    UUID id,
    String sku,
    String name,
    @Nullable String description,
    @Nullable String category,
    @Nullable String unit,
    List<ProductProfile.FieldValue> fields) {

  public PublicProduct {
    fields = List.copyOf(fields);
  }
}
