package com.agentshelf.catalog;

import java.util.List;

/**
 * A category name that listed suppliers use, ignoring case, with the public fields its products can
 * have.
 */
public record MarketplaceCategory(
    String name, long products, long suppliers, List<CategoryInfo.Field> fields) {

  public MarketplaceCategory {
    fields = List.copyOf(fields);
  }
}
