package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.application.AttributeFilter.ContainsAny;
import com.agentshelf.catalog.internal.application.AttributeFilter.Range;
import com.agentshelf.catalog.internal.application.AttributeFilter.TextIn;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.domain.FieldValues;
import com.agentshelf.shared.DomainException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Checks untrusted filters on custom field values against a category's template (ADR 0023): the
 * same rules for the dashboard and, later, for agents. Unknown keys and wrong value types are
 * errors that name the valid fields, so the caller can correct itself.
 */
public final class AttributeFilters {

  public static final int MAX_FILTERS = 10;
  private static final int MAX_VALUES = 100;

  private AttributeFilters() {}

  /**
   * Filters by key. A value is: a single value (exact; text ignoring case), a list (any of them;
   * not for long text), or an object with {@code min} and/or {@code max} (number and date fields).
   */
  public static List<AttributeFilter> parse(
      String categoryName,
      Map<String, ? extends @Nullable Object> raw,
      List<FieldDefinition> template) {
    if (raw.size() > MAX_FILTERS) {
      throw new DomainException("Filter on at most " + MAX_FILTERS + " fields at once.", "filters");
    }
    Map<String, FieldDefinition> byKey = new LinkedHashMap<>();
    template.forEach(f -> byKey.put(f.key(), f));
    List<AttributeFilter> filters = new ArrayList<>();
    for (Map.Entry<String, ? extends @Nullable Object> entry : raw.entrySet()) {
      FieldDefinition field = byKey.get(entry.getKey());
      if (field == null) {
        throw new DomainException(unknownKey(categoryName, entry.getKey(), template), "filters");
      }
      Object value = entry.getValue();
      if (value == null) {
        throw invalid(field, "needs a value.");
      }
      filters.add(filter(field, value));
    }
    return List.copyOf(filters);
  }

  private static AttributeFilter filter(FieldDefinition field, Object value) {
    if (value instanceof Map<?, ?> bounds) {
      return range(field, bounds);
    }
    if (value instanceof Collection<?> list) {
      if (field.type() == FieldType.LONG_TEXT) {
        throw invalid(field, "takes one value, not a list.");
      }
      if (list.isEmpty() || list.size() > MAX_VALUES) {
        throw invalid(field, "needs 1 to " + MAX_VALUES + " values.");
      }
      return anyOf(field, list);
    }
    return anyOf(field, List.of(value));
  }

  private static AttributeFilter anyOf(FieldDefinition field, Collection<?> values) {
    List<Object> stored = new ArrayList<>();
    for (Object value : values) {
      stored.add(exact(field, value));
    }
    return field.type() == FieldType.TEXT || field.type() == FieldType.LONG_TEXT
        ? new TextIn(
            field.key(), stored.stream().map(v -> ((String) v).toLowerCase(Locale.ROOT)).toList())
        : new ContainsAny(stored.stream().map(v -> containing(field, v)).toList());
  }

  private static Range range(FieldDefinition field, Map<?, ?> bounds) {
    if (field.type() != FieldType.NUMBER && field.type() != FieldType.DATE) {
      throw invalid(field, "can't be filtered by a range: only number and date fields can.");
    }
    for (Object key : bounds.keySet()) {
      if (!"min".equals(key) && !"max".equals(key)) {
        throw invalid(field, "takes a range with min and max only.");
      }
    }
    Object min = bounds.get("min") == null ? null : exact(field, bounds.get("min"));
    Object max = bounds.get("max") == null ? null : exact(field, bounds.get("max"));
    if (min == null && max == null) {
      throw invalid(field, "needs a min, a max or both.");
    }
    if (min != null && max != null && compare(min, max) > 0) {
      throw invalid(field, "has a min larger than its max.");
    }
    return new Range(field.key(), json(min), json(max));
  }

  /** The value in its stored form, checked like a product's value. */
  private static Object exact(FieldDefinition field, @Nullable Object value) {
    // A single choice is matched like a one-choice field, also for "several choices" fields.
    FieldDefinition single =
        field.type() == FieldType.MULTI_CHOICE
            ? new FieldDefinition(
                field.key(), field.label(), FieldType.CHOICE, null, false, field.choices())
            : field;
    Object stored = FieldValues.convert(single, value);
    if (stored == null) {
      throw invalid(field, "needs a value.");
    }
    return stored;
  }

  @SuppressWarnings("unchecked")
  private static int compare(Object a, Object b) {
    return ((Comparable<Object>) a).compareTo(b);
  }

  private static @Nullable String json(@Nullable Object value) {
    if (value == null) {
      return null;
    }
    return value instanceof BigDecimal d
        ? FieldValues.plain(d)
        : JsonNodeFactory.instance.stringNode((String) value).toString();
  }

  /** {"key": value}, or {"key": [value]} for a field with several choices. */
  private static String containing(FieldDefinition field, Object stored) {
    ObjectNode node = JsonNodeFactory.instance.objectNode();
    switch (stored) {
      case String s when field.type() == FieldType.MULTI_CHOICE ->
          node.putArray(field.key()).add(s);
      case String s -> node.put(field.key(), s);
      case BigDecimal d -> node.put(field.key(), d);
      case Boolean b -> node.put(field.key(), b);
      default -> throw new IllegalStateException("Unexpected value " + stored.getClass());
    }
    return node.toString();
  }

  private static String unknownKey(
      String categoryName, String key, List<FieldDefinition> template) {
    String shown = key.length() <= 40 ? key : key.substring(0, 40) + "…";
    if (template.isEmpty()) {
      return "Category \"" + categoryName + "\" has no fields to filter by.";
    }
    return "Category \""
        + categoryName
        + "\" has no field \""
        + shown
        + "\". Its fields are: "
        + template.stream().map(FieldDefinition::key).collect(Collectors.joining(", "))
        + ".";
  }

  private static DomainException invalid(FieldDefinition field, String problem) {
    return new DomainException("Filter " + field.key() + " " + problem, "filters." + field.key());
  }
}
