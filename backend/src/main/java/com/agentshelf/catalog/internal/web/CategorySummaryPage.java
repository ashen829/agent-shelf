package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.application.CategoryService.CategorySummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/** Categories with how many fields and active products each has. */
record CategorySummaryPage(
    List<CategorySummaryItem> items, int page, int size, long totalItems, int totalPages) {

  record CategorySummaryItem(
      UUID id,
      String name,
      @Schema(nullable = true, description = "The category above it") @Nullable UUID parentId,
      @Schema(nullable = true) @Nullable String parentName,
      int fieldCount,
      @Schema(description = "Active products in the category itself") long productCount,
      @Schema(description = "Active products in its subcategories") long subcategoryProductCount,
      long version) {}

  static CategorySummaryPage from(Page<CategorySummary> page) {
    return new CategorySummaryPage(
        page.getContent().stream()
            .map(s ->
                new CategorySummaryItem(
                    s.category().id(),
                    s.category().name(),
                    s.category().parentId(),
                    s.parentName(),
                    s.category().fieldDefinitions().size(),
                    s.productCount(),
                    s.belowCount(),
                    s.category().version()))
            .toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
