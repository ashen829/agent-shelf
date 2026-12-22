package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.Category;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One category with its whole template. */
record CategoryResponse(
    UUID id, String name, List<CategoryFieldDto> fields, long version, Instant updatedAt) {

  static CategoryResponse from(Category category) {
    return new CategoryResponse(
        category.id(),
        category.name(),
        category.fieldDefinitions().stream().map(CategoryFieldDto::from).toList(),
        category.version(),
        category.updatedAt());
  }
}
