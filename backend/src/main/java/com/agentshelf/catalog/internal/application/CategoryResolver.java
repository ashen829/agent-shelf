package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.shared.Ids;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns the category name that came with a product (from the dashboard, a price list or an approved
 * AI suggestion) into the supplier's category, creating it when it doesn't exist yet. Names are
 * matched ignoring case, so "pipes" finds "Pipes".
 */
@Component
public class CategoryResolver {

  private final CategoryRepository categories;

  CategoryResolver(CategoryRepository categories) {
    this.categories = categories;
  }

  @Transactional
  public @Nullable Category resolve(UUID supplierId, @Nullable String name) {
    if (name == null || name.isBlank()) {
      return null;
    }
    String clean = Category.checkedName(name);
    return categories
        .findByName(supplierId, clean)
        .orElseGet(() -> {
          categories.insertIfAbsent(Ids.newId(), supplierId, clean, Instant.now());
          return categories.findByName(supplierId, clean).orElseThrow();
        });
  }
}
