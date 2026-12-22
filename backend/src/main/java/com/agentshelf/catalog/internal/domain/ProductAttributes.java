package com.agentshelf.catalog.internal.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A product's custom field values (ADR 0020): field key to stored value (see {@link FieldValues}).
 * A value that was checked against a template can only be made by {@link #check}; values read from
 * the database were checked when they were written.
 */
public final class ProductAttributes {

  public static final ProductAttributes EMPTY = new ProductAttributes(Map.of());

  private static final JsonMapper JSON =
      JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

  private final Map<String, Object> values;

  private ProductAttributes(Map<String, Object> values) {
    this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
  }

  /**
   * Checks every value against the template and returns them in template order.
   *
   * @param requireAll whether a required field must have a value (the supplier saving a product)
   * @throws ProductRuleViolation naming the field when a value doesn't fit, a key is unknown or a
   *     required value is missing
   */
  public static ProductAttributes check(
      Map<String, ? extends @Nullable Object> raw,
      List<FieldDefinition> template,
      boolean requireAll) {
    if (template.isEmpty()) {
      if (raw.values().stream().anyMatch(Objects::nonNull)) {
        throw new ProductRuleViolation(
            "attributes", "Choose a category with fields before giving field values.");
      }
      return EMPTY;
    }
    Map<String, FieldDefinition> byKey = new LinkedHashMap<>();
    template.forEach(f -> byKey.put(f.key(), f));
    for (String key : raw.keySet()) {
      if (!byKey.containsKey(key)) {
        throw new ProductRuleViolation(
            "attributes", "This category has no field \"" + shorten(key) + "\".");
      }
    }
    Map<String, Object> checked = new LinkedHashMap<>();
    for (FieldDefinition field : template) {
      Object value = FieldValues.convert(field, raw.get(field.key()));
      if (value != null) {
        checked.put(field.key(), value);
      } else if (requireAll && field.required()) {
        throw new ProductRuleViolation(
            "attributes." + field.key(), field.label() + " is required.");
      }
    }
    return new ProductAttributes(checked);
  }

  /**
   * The values that still fit another template: same key, and a value valid for the field there.
   * Used when a product moves to another category (or its category changes) without new values.
   */
  public ProductAttributes retainFor(List<FieldDefinition> template) {
    Map<String, Object> kept = new LinkedHashMap<>();
    for (FieldDefinition field : template) {
      Object current = values.get(field.key());
      if (current == null) {
        continue;
      }
      try {
        Object value = FieldValues.convert(field, current);
        if (value != null) {
          kept.put(field.key(), value);
        }
      } catch (ProductRuleViolation e) {
        // The field has another type or other choices there: the value is dropped.
      }
    }
    return kept.size() == values.size() && kept.equals(values) ? this : new ProductAttributes(kept);
  }

  public boolean isEmpty() {
    return values.isEmpty();
  }

  public @Nullable Object get(String key) {
    return values.get(key);
  }

  /** As the API shows them: numbers become plain decimal text, like money. */
  public Map<String, Object> toApi() {
    Map<String, Object> api = new LinkedHashMap<>();
    values.forEach(
        (key, value) -> api.put(key, value instanceof BigDecimal d ? FieldValues.plain(d) : value));
    return api;
  }

  /**
   * The JSON object stored in {@code catalog.product.attributes}. Numbers are exact JSON numbers.
   */
  public String toJson() {
    ObjectNode node = JsonNodeFactory.instance.objectNode();
    values.forEach((key, value) -> {
      switch (value) {
        case String s -> node.put(key, s);
        case BigDecimal d -> node.put(key, d);
        case Boolean b -> node.put(key, b);
        case List<?> list -> {
          ArrayNode array = node.putArray(key);
          list.forEach(item -> array.add(String.valueOf(item)));
        }
        default -> throw new IllegalStateException("Unexpected value type " + value.getClass());
      }
    });
    return JSON.writeValueAsString(node);
  }

  /** Values read back from the database, as {@link #toJson} wrote them. */
  public static ProductAttributes fromJson(String json) {
    JsonNode node = JSON.readTree(json);
    Map<String, Object> read = new LinkedHashMap<>();
    for (Map.Entry<String, JsonNode> entry : node.properties()) {
      JsonNode value = entry.getValue();
      if (value.isString()) {
        read.put(entry.getKey(), value.asString());
      } else if (value.isNumber()) {
        read.put(entry.getKey(), value.decimalValue());
      } else if (value.isBoolean()) {
        read.put(entry.getKey(), value.booleanValue());
      } else if (value.isArray()) {
        List<String> items = new ArrayList<>();
        value.forEach(item -> items.add(item.asString()));
        read.put(entry.getKey(), List.copyOf(items));
      }
    }
    return new ProductAttributes(read);
  }

  @Override
  public boolean equals(@Nullable Object other) {
    return other instanceof ProductAttributes that && values.equals(that.values);
  }

  @Override
  public int hashCode() {
    return values.hashCode();
  }

  @Override
  public String toString() {
    return values.toString();
  }

  private static String shorten(String text) {
    return text.length() <= 40 ? text : text.substring(0, 40) + "…";
  }
}
