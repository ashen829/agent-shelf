package com.agentshelf.catalog.internal.application;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One checked filter on custom field values (ADR 0020 and 0023). Values are already in their stored
 * form, so the query can compare them directly. Made only by {@link AttributeFilters#parse}.
 */
public sealed interface AttributeFilter {

  /**
   * Any of these JSON objects is contained in the product's values ({@code attributes @> json}): a
   * yes/no, a number, a date, a choice, or one choice of several. Uses the GIN index.
   */
  record ContainsAny(List<String> json) implements AttributeFilter {
    public ContainsAny {
      json = List.copyOf(json);
    }
  }

  /** A text field's whole value is one of these, ignoring case. They are lower-cased. */
  record TextIn(String key, List<String> values) implements AttributeFilter {
    public TextIn {
      values = List.copyOf(values);
    }
  }

  /**
   * A number or date between {@code min} and {@code max} (both included, either may be missing): a
   * SQL/JSON path with the bounds passed as variables, never written into the path.
   */
  record Range(String key, @Nullable String minJson, @Nullable String maxJson)
      implements AttributeFilter {

    /** The path: the key is a checked field key, so it can't break out of its quotes. */
    public String path() {
      StringBuilder condition = new StringBuilder();
      if (minJson != null) {
        condition.append("@ >= $min");
      }
      if (maxJson != null) {
        condition.append(condition.isEmpty() ? "" : " && ").append("@ <= $max");
      }
      return "$.\"" + key + "\" ? (" + condition + ")";
    }

    /** The variables object, such as {"min": 2018, "max": 2022}. */
    public String variables() {
      StringBuilder json = new StringBuilder("{");
      if (minJson != null) {
        json.append("\"min\":").append(minJson);
      }
      if (maxJson != null) {
        json.append(minJson != null ? "," : "").append("\"max\":").append(maxJson);
      }
      return json.append('}').toString();
    }
  }
}
