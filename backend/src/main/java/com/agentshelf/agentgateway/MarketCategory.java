package com.agentshelf.agentgateway;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A category of the marketplace, with the public fields its products can be filtered by.
 *
 * @param parent the category it is under, if any
 */
public record MarketCategory(
    String name, @Nullable String parent, long products, List<Field> fields) {

  public record Field(
      String key, String label, String type, @Nullable String unit, List<String> choices) {}
}
