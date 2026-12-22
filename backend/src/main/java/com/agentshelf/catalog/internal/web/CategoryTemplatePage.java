package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.application.CategoryTemplates.Template;
import java.util.List;
import org.springframework.data.domain.Page;

/** Starter templates a supplier can copy into a category of their own. */
record CategoryTemplatePage(
    List<CategoryTemplateItem> items, int page, int size, long totalItems, int totalPages) {

  record CategoryTemplateItem(
      String id, String name, String description, List<CategoryFieldDto> fields) {}

  static CategoryTemplatePage from(Page<Template> page) {
    return new CategoryTemplatePage(
        page.getContent().stream()
            .map(t ->
                new CategoryTemplateItem(
                    t.id(),
                    t.name(),
                    t.description(),
                    t.fields().stream().map(CategoryFieldDto::from).toList()))
            .toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
