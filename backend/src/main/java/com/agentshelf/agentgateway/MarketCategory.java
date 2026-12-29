package com.agentshelf.agentgateway;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A category of the marketplace, with the public fields its products can be filtered by. */
public record MarketCategory(String name, long products, List<Field> fields) {

  public record Field(
      String key, String label, String type, @Nullable String unit, List<String> choices) {}
}
