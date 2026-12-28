package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.DomainException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * One field of a category template as the supplier describes it. The constructor checks every rule
 * of ADR 0020, so an invalid definition can't exist.
 *
 * @param marketplaceVisible whether buyers in the marketplace see the field and can filter by it
 *     (ADR 0027). The supplier's own agent keys and dashboard always see every field.
 */
public record FieldDefinition(
    String key,
    String label,
    FieldType type,
    @Nullable String unit,
    boolean required,
    List<String> choices,
    boolean marketplaceVisible) {

  public static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{0,39}");

  /** Control characters (line breaks, tabs, …): never part of a label or a choice. */
  private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

  public static final int MAX_LABEL = 100;
  public static final int MAX_UNIT = 30;
  public static final int MAX_CHOICES = 100;
  public static final int MAX_CHOICE_LENGTH = 100;

  public FieldDefinition {
    key = key.strip();
    label = CONTROL.matcher(label).replaceAll("").strip();
    unit = unit == null || unit.isBlank() ? null : unit.strip();
    choices = normalize(choices);

    if (!KEY.matcher(key).matches()) {
      throw new DomainException(
          "Field key \""
              + shorten(key)
              + "\" must start with a lower-case letter and have at most 40 lower-case letters,"
              + " digits or underscores.");
    }
    if (label.isEmpty() || label.length() > MAX_LABEL) {
      throw new DomainException("The label of field " + key + " must be 1 to 100 characters.");
    }
    if (unit != null && type != FieldType.NUMBER) {
      throw new DomainException("Only number fields can have a unit (field " + key + ").");
    }
    if (unit != null && unit.length() > MAX_UNIT) {
      throw new DomainException("The unit of field " + key + " must be at most 30 characters.");
    }
    if (type.hasChoices()) {
      if (choices.isEmpty() || choices.size() > MAX_CHOICES) {
        throw new DomainException("Field " + key + " needs 1 to 100 choices.");
      }
      Set<String> seen = new HashSet<>();
      for (String choice : choices) {
        if (choice.length() > MAX_CHOICE_LENGTH) {
          throw new DomainException("A choice of field " + key + " is longer than 100 characters.");
        }
        if (!seen.add(choice.toLowerCase(Locale.ROOT))) {
          throw new DomainException(
              "Field " + key + " lists the choice \"" + shorten(choice) + "\" twice.");
        }
      }
    } else if (!choices.isEmpty()) {
      throw new DomainException("Only choice fields can have choices (field " + key + ").");
    }
  }

  /** A field that stays hidden in the marketplace until the supplier decides otherwise. */
  public FieldDefinition(
      String key,
      String label,
      FieldType type,
      @Nullable String unit,
      boolean required,
      List<String> choices) {
    this(key, label, type, unit, required, choices, false);
  }

  private static List<String> normalize(List<String> raw) {
    List<String> clean = new ArrayList<>();
    for (String choice : raw) {
      String stripped = CONTROL.matcher(choice).replaceAll("").strip();
      if (stripped.isEmpty()) {
        throw new DomainException("A choice can't be empty.");
      }
      clean.add(stripped);
    }
    return List.copyOf(clean);
  }

  private static String shorten(String text) {
    return text.length() <= 40 ? text : text.substring(0, 40) + "…";
  }
}
