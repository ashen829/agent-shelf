package com.agentshelf.catalog;

import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.domain.FieldValues;
import com.agentshelf.catalog.internal.domain.ProductRuleViolation;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A custom field of a product's category that has no value yet, for modules that suggest one.
 *
 * @param type TEXT, LONG_TEXT, NUMBER, YES_NO, DATE, CHOICE or MULTI_CHOICE
 * @param choices the allowed values of a choice field; empty for the others
 */
public record EmptyField(
    String key, String label, String type, @Nullable String unit, List<String> choices) {

  public EmptyField {
    choices = List.copyOf(choices);
  }

  /** The label as people read it: "Mileage (km)". */
  public String labelWithUnit() {
    return unit == null ? label : label + " (" + unit + ")";
  }

  /**
   * The value in its standard spelling ("Yes" becomes "yes", a choice is written as in the
   * template), or empty when it doesn't fit the field. Several choices are separated by ";".
   */
  public Optional<String> accept(String text) {
    FieldDefinition field =
        new FieldDefinition(key, label, FieldType.valueOf(type), unit, false, choices);
    try {
      return Optional.ofNullable(FieldValues.fromText(field, text)).map(FieldValues::toText);
    } catch (ProductRuleViolation e) {
      return Optional.empty();
    }
  }
}
