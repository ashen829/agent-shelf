package com.agentshelf.catalog;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A category name that listed suppliers use, ignoring case, with the public fields its products can
 * have.
 *
 * @param parent the category most of these suppliers put it under, if any
 * @param products also those of its subcategories
 */
public record MarketplaceCategory(
    String name,
    @Nullable String parent,
    long products,
    long suppliers,
    List<CategoryInfo.Field> fields) {

  public MarketplaceCategory {
    fields = List.copyOf(fields);
  }
}
