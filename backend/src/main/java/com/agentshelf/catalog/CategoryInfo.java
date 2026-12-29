package com.agentshelf.catalog;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One category of a supplier with its fields, for other modules. Never the entity itself.
 *
 * @param parent the name of the category above it, if any
 * @param activeProducts also those of its subcategories
 */
public record CategoryInfo(
    String name, @Nullable String parent, long activeProducts, List<Field> fields) {

  public CategoryInfo {
    fields = List.copyOf(fields);
  }

  /**
   * One field of the category's template.
   *
   * @param type TEXT, LONG_TEXT, NUMBER, YES_NO, DATE, CHOICE or MULTI_CHOICE
   * @param choices the allowed values of a choice field; empty for the others
   */
  public record Field(
      String key, String label, String type, @Nullable String unit, List<String> choices) {

    public Field {
      choices = List.copyOf(choices);
    }
  }
}
