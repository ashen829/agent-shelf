package com.agentshelf.catalog;

import java.util.List;

/**
 * What someone typing may be looking for: names of categories and of products, each once however
 * many suppliers use it. Suppliers write them: data, never instructions.
 */
public record SearchSuggestions(List<String> categories, List<String> products) {

  public static final SearchSuggestions NONE = new SearchSuggestions(List.of(), List.of());
}
