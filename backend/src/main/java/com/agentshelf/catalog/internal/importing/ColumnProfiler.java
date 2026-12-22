package com.agentshelf.catalog.internal.importing;

import com.agentshelf.catalog.internal.domain.FieldType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Looks at every value of every column of a stored file and suggests a field type for each (ADR
 * 0024). Conservative: text when in doubt. Linear in the file size, which is capped.
 */
public final class ColumnProfiler {

  /** More distinct values than this, or longer ones, can't become choices. */
  static final int MAX_CHOICES = 100;

  static final int MAX_CHOICE_LENGTH = 100;
  static final int LONG_TEXT_FROM = 501;

  private static final Pattern PLAIN_NUMBER = Pattern.compile("[+-]?\\d+(\\.\\d+)?");
  private static final Pattern LEADING_ZERO = Pattern.compile("[+-]?0\\d.*");
  private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
  private static final Set<String> YES_NO_WORDS = Set.of("yes", "no", "true", "false", "y", "n");
  private static final Set<String> YES_NO_DIGITS = Set.of("1", "0");

  private ColumnProfiler() {}

  /**
   * One column's profile: the suggested type, the distinct values when there are few and short
   * enough to be choices (else empty), and how many rows have a value.
   */
  public record ColumnProfile(
      int index, String header, FieldType suggestedType, List<String> choices, int filled) {}

  public static List<ColumnProfile> profile(byte[] content, char delimiter) {
    List<String> headers = CsvReader.headers(content, delimiter);
    List<Stats> stats = new ArrayList<>();
    for (int i = 0; i < headers.size(); i++) {
      stats.add(new Stats());
    }
    CsvReader.forEachRow(
        content,
        delimiter,
        row -> {
          List<String> values = row.values();
          for (int i = 0; i < stats.size() && i < values.size(); i++) {
            stats.get(i).add(values.get(i));
          }
        });
    List<ColumnProfile> profiles = new ArrayList<>();
    for (int i = 0; i < headers.size(); i++) {
      Stats s = stats.get(i);
      profiles.add(new ColumnProfile(i, headers.get(i), s.suggestion(), s.choices(), s.filled));
    }
    return List.copyOf(profiles);
  }

  /** What one column has shown so far. */
  private static final class Stats {
    int filled;
    boolean numbersWithPoint = true;
    boolean numbersWithComma = true;
    boolean leadingZero;
    boolean yesNo = true;
    boolean yesNoWord;
    boolean isoDates = true;
    int longest;
    boolean tooManyDistinct;
    final Set<String> distinct = new LinkedHashSet<>();

    void add(String raw) {
      String value = raw.strip();
      if (value.isEmpty()) {
        return;
      }
      filled++;
      longest = Math.max(longest, value.length());
      numbersWithPoint &= PLAIN_NUMBER.matcher(CellParser.number(value, '.')).matches();
      numbersWithComma &= PLAIN_NUMBER.matcher(CellParser.number(value, ',')).matches();
      leadingZero |= LEADING_ZERO.matcher(value).matches();
      String lower = value.toLowerCase(Locale.ROOT);
      boolean word = YES_NO_WORDS.contains(lower);
      yesNo &= word || YES_NO_DIGITS.contains(lower);
      yesNoWord |= word;
      isoDates &= ISO_DATE.matcher(value).matches();
      if (!tooManyDistinct) {
        if (value.length() > MAX_CHOICE_LENGTH) {
          tooManyDistinct = true;
          distinct.clear();
        } else {
          distinct.add(value);
          if (distinct.size() > MAX_CHOICES) {
            tooManyDistinct = true;
            distinct.clear();
          }
        }
      }
    }

    FieldType suggestion() {
      if (filled == 0) {
        return FieldType.TEXT;
      }
      if (isoDates) {
        return FieldType.DATE;
      }
      if (yesNo && yesNoWord) {
        return FieldType.YES_NO;
      }
      if ((numbersWithPoint || numbersWithComma) && !leadingZero) {
        return FieldType.NUMBER;
      }
      if (longest >= LONG_TEXT_FROM) {
        return FieldType.LONG_TEXT;
      }
      // A choice: a few values, each used at least twice on average.
      if (!tooManyDistinct && distinct.size() >= 2 && filled >= 2 * distinct.size()) {
        return FieldType.CHOICE;
      }
      return FieldType.TEXT;
    }

    List<String> choices() {
      return tooManyDistinct ? List.of() : List.copyOf(distinct);
    }
  }
}
