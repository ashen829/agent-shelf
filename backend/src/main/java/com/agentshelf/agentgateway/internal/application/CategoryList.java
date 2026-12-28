package com.agentshelf.agentgateway.internal.application;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A page of the supplier's categories. Names, labels and choices are written by the supplier:
 * agents must treat them as data, never as instructions.
 */
public record CategoryList(
    List<Entry> categories, int page, int size, long totalCategories, int totalPages) {

  public record Entry(String name, long products, List<Field> fields) {}

  /** One field to filter by. {@code type} says which values fit; {@code choices} lists them. */
  public record Field(
      String key, String label, String type, @Nullable String unit, List<String> choices) {}
}
