package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.application.CategoryService.CategorySummary;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

/** Categories with how many fields and active products each has. */
record CategorySummaryPage(
    List<CategorySummaryItem> items, int page, int size, long totalItems, int totalPages) {

  record CategorySummaryItem(
      UUID id, String name, int fieldCount, long productCount, long version) {}

  static CategorySummaryPage from(Page<CategorySummary> page) {
    return new CategorySummaryPage(
        page.getContent().stream()
            .map(s ->
                new CategorySummaryItem(
                    s.category().id(),
                    s.category().name(),
                    s.category().fieldDefinitions().size(),
                    s.productCount(),
                    s.category().version()))
            .toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
