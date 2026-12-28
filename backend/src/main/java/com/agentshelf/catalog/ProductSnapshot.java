package com.agentshelf.catalog;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A product's descriptive fields at one version, for other modules that suggest changes (AI
 * cleanup). Prices and stock are left out on purpose: those are never suggested.
 *
 * @param emptyFields the custom fields of the product's category that have no value yet
 */
public record ProductSnapshot(
    UUID id,
    long version,
    String sku,
    String name,
    @Nullable String description,
    @Nullable String category,
    @Nullable String unit,
    List<EmptyField> emptyFields) {

  public ProductSnapshot {
    emptyFields = List.copyOf(emptyFields);
  }
}
