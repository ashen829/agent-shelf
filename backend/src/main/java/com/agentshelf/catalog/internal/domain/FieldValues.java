package com.agentshelf.catalog.internal.domain;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Turns one untrusted value (from the dashboard, an import or an agent) into the stored form of a
 * field's type, or explains why it can't (ADR 0020). Stored forms: text, dates and choices are
 * strings, numbers are {@link BigDecimal}, yes/no is a boolean, several choices are a list of
 * strings in template order.
 */
public final class FieldValues {

  /** At most 6 decimal places and smaller than 10^15 in size. */
  public static final int MAX_SCALE = 6;

  public static final BigDecimal LIMIT = new BigDecimal("1000000000000000");

  /**
   * Plain decimal text. Capped at 30 digits on each side, so huge input is refused before parsing;
   * the size and decimal-place limits then give the precise reason.
   */
  private static final Pattern DECIMAL = Pattern.compile("[+-]?\\d{1,30}(\\.\\d{1,30})?");

  private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

  private FieldValues() {}

  /**
   * The stored form of {@code raw}, or {@code null} when it means "not set" (null, blank text, an
   * empty list).
   *
   * @throws ProductRuleViolation naming {@code attributes.<key>} when the value doesn't fit
   */
  public static @Nullable Object convert(FieldDefinition field, @Nullable Object raw) {
    if (raw == null) {
      return null;
    }
    return switch (field.type()) {
      case TEXT, LONG_TEXT -> text(field, raw);
      case NUMBER -> number(field, raw);
      case YES_NO -> yesNo(field, raw);
      case DATE -> date(field, raw);
      case CHOICE -> choice(field, raw);
      case MULTI_CHOICE -> choices(field, raw);
    };
  }

  /**
   * As {@link #convert}, from one line of text: several choices are separated by ";". {@link
   * #toText} writes the same form.
   */
  public static @Nullable Object fromText(FieldDefinition field, String text) {
    return convert(field, field.type() == FieldType.MULTI_CHOICE ? List.of(text.split(";")) : text);
  }

  /** A stored value as one line of text: "45000.5", "yes", "ABS; Airbags". */
  public static String toText(Object stored) {
    return switch (stored) {
      case BigDecimal number -> plain(number);
      case Boolean yes -> yes ? "yes" : "no";
      case Collection<?> items ->
          items.stream().map(String::valueOf).collect(Collectors.joining("; "));
      default -> stored.toString();
    };
  }

  /** A number as written in the API: plain decimal text, never scientific notation. */
  public static String plain(BigDecimal number) {
    return number.toPlainString();
  }

  private static @Nullable String text(FieldDefinition field, Object raw) {
    if (!(raw instanceof String s)) {
      throw invalid(field, field.label() + " must be text.");
    }
    String stripped = s.strip();
    if (stripped.isEmpty()) {
      return null;
    }
    if (stripped.indexOf('\0') >= 0) {
      throw invalid(field, field.label() + " contains a character that can't be stored.");
    }
    if (stripped.length() > field.type().maxLength()) {
      throw invalid(
          field, field.label() + " must be at most " + field.type().maxLength() + " characters.");
    }
    return stripped;
  }

  private static @Nullable BigDecimal number(FieldDefinition field, Object raw) {
    BigDecimal value;
    if (raw instanceof String s) {
      String stripped = s.strip();
      if (stripped.isEmpty()) {
        return null;
      }
      if (!DECIMAL.matcher(stripped).matches()) {
        throw invalid(field, field.label() + " must be a number, for example 12.5.");
      }
      value = new BigDecimal(stripped);
    } else if (raw instanceof BigDecimal d) {
      value = d;
    } else if (raw instanceof Integer || raw instanceof Long || raw instanceof Short) {
      value = BigDecimal.valueOf(((Number) raw).longValue());
    } else if (raw instanceof BigInteger i) {
      value = new BigDecimal(i);
    } else if (raw instanceof Double || raw instanceof Float) {
      double d = ((Number) raw).doubleValue();
      if (!Double.isFinite(d)) {
        throw invalid(field, field.label() + " must be a number, for example 12.5.");
      }
      // The shortest text that reads back as the same double, not its binary expansion.
      value = new BigDecimal(Double.toString(d));
    } else {
      throw invalid(field, field.label() + " must be a number, for example 12.5.");
    }
    BigDecimal normal = value.stripTrailingZeros();
    if (normal.scale() < 0) {
      normal = normal.setScale(0);
    }
    if (normal.scale() > MAX_SCALE) {
      throw invalid(field, field.label() + " can have at most 6 decimal places.");
    }
    if (normal.abs().compareTo(LIMIT) >= 0) {
      throw invalid(field, field.label() + " must be smaller than 1,000,000,000,000,000.");
    }
    return normal;
  }

  private static Boolean yesNo(FieldDefinition field, Object raw) {
    if (raw instanceof Boolean b) {
      return b;
    }
    if (raw instanceof String s) {
      switch (s.strip().toLowerCase(Locale.ROOT)) {
        case "true", "yes" -> {
          return Boolean.TRUE;
        }
        case "false", "no" -> {
          return Boolean.FALSE;
        }
        default -> {
          // Falls through to the error below.
        }
      }
    }
    throw invalid(field, field.label() + " must be yes or no.");
  }

  private static @Nullable String date(FieldDefinition field, Object raw) {
    if (!(raw instanceof String s)) {
      throw invalid(field, field.label() + " must be a date like 2025-03-31.");
    }
    String stripped = s.strip();
    if (stripped.isEmpty()) {
      return null;
    }
    if (!ISO_DATE.matcher(stripped).matches()) {
      throw invalid(field, field.label() + " must be a date like 2025-03-31.");
    }
    try {
      return LocalDate.parse(stripped).toString();
    } catch (DateTimeParseException e) {
      throw invalid(field, field.label() + " is not a real date: " + stripped + ".");
    }
  }

  private static @Nullable String choice(FieldDefinition field, Object raw) {
    if (!(raw instanceof String s)) {
      throw invalid(field, field.label() + " must be one of: " + choiceList(field) + ".");
    }
    String stripped = s.strip();
    if (stripped.isEmpty()) {
      return null;
    }
    return match(field, stripped);
  }

  private static @Nullable List<String> choices(FieldDefinition field, Object raw) {
    Collection<?> items;
    if (raw instanceof Collection<?> c) {
      items = c;
    } else if (raw instanceof String s) {
      items = List.of(s);
    } else {
      throw invalid(field, field.label() + " must be a list of choices.");
    }
    List<String> picked = new ArrayList<>();
    for (Object item : items) {
      if (!(item instanceof String s)) {
        throw invalid(field, field.label() + " must be a list of choices.");
      }
      String stripped = s.strip();
      if (!stripped.isEmpty()) {
        picked.add(match(field, stripped));
      }
    }
    // Template order, each choice once: the same selection is always stored the same way.
    List<String> ordered = field.choices().stream().filter(picked::contains).toList();
    return ordered.isEmpty() ? null : ordered;
  }

  /** The template's own spelling of a choice, matched ignoring case. */
  private static String match(FieldDefinition field, String value) {
    for (String choice : field.choices()) {
      if (choice.equalsIgnoreCase(value)) {
        return choice;
      }
    }
    throw invalid(field, field.label() + " must be one of: " + choiceList(field) + ".");
  }

  private static String choiceList(FieldDefinition field) {
    List<String> choices = field.choices();
    String shown = String.join(", ", choices.subList(0, Math.min(10, choices.size())));
    return choices.size() > 10 ? shown + " and " + (choices.size() - 10) + " more" : shown;
  }

  private static ProductRuleViolation invalid(FieldDefinition field, String message) {
    return new ProductRuleViolation("attributes." + field.key(), message);
  }
}
