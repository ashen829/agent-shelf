package com.agentshelf.catalog.internal.importing;

import com.agentshelf.catalog.internal.domain.FieldDefinition;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Reads a price list cell for a custom field (ADR 0024). Only the file's own conventions are
 * handled here (decimal separator, y/n and 1/0, several choices separated by ";"); the field's
 * rules are then applied by {@code FieldValues}, as for any value.
 */
final class ImportCells {

  /** Separates several choices in one cell. Commas are common inside choices, so they are not. */
  static final String CHOICE_SEPARATOR = ";";

  private ImportCells() {}

  /** The value to check, or null for an empty cell. */
  static @Nullable Object raw(FieldDefinition field, String cell, char decimalSeparator) {
    String text = cell.strip();
    if (text.isEmpty()) {
      return null;
    }
    return switch (field.type()) {
      case NUMBER -> CellParser.number(text, decimalSeparator);
      case YES_NO ->
          switch (text.toLowerCase(Locale.ROOT)) {
            case "y", "1" -> "yes";
            case "n", "0" -> "no";
            default -> text;
          };
      case MULTI_CHOICE -> choices(text);
      default -> text;
    };
  }

  static List<String> choices(String text) {
    return Arrays.stream(text.split(CHOICE_SEPARATOR))
        .map(String::strip)
        .filter(s -> !s.isEmpty())
        .toList();
  }
}
