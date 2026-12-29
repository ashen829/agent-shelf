package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.application.CategoryService.CategoryDetail;
import com.agentshelf.catalog.internal.domain.Category;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One category with its whole template. */
record CategoryResponse(
    UUID id,
    String name,
    @Schema(nullable = true, description = "The category above it") @Nullable UUID parentId,
    @Schema(nullable = true) @Nullable String parentName,
    List<CategoryFieldDto> fields,
    long version,
    Instant updatedAt) {

  static CategoryResponse from(CategoryDetail detail) {
    Category category = detail.category();
    return new CategoryResponse(
        category.id(),
        category.name(),
        category.parentId(),
        detail.parentName(),
        category.fieldDefinitions().stream().map(CategoryFieldDto::from).toList(),
        category.version(),
        category.updatedAt());
  }
}
