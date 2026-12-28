package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FieldValuesTest {

  private static FieldDefinition field(FieldType type, String... choices) {
    return new FieldDefinition("f", "Field", type, null, false, List.of(choices));
  }

  private static final FieldDefinition TEXT = field(FieldType.TEXT);
  private static final FieldDefinition LONG = field(FieldType.LONG_TEXT);
  private static final FieldDefinition NUMBER = field(FieldType.NUMBER);
  private static final FieldDefinition YES_NO = field(FieldType.YES_NO);
  private static final FieldDefinition DATE = field(FieldType.DATE);
  private static final FieldDefinition FUEL = field(FieldType.CHOICE, "Petrol", "Diesel");
  private static final FieldDefinition AMENITIES =
      field(FieldType.MULTI_CHOICE, "Wi-Fi", "TV", "Kitchen");

  @Test
  void nullMeansNotSetForEveryType() {
    for (FieldType type : FieldType.values()) {
      FieldDefinition f = type.hasChoices() ? field(type, "A") : field(type);
      assertThat(FieldValues.convert(f, null)).as(type.name()).isNull();
    }
  }

  @Test
  void textIsTrimmedAndBlankMeansNotSet() {
    assertThat(FieldValues.convert(TEXT, "  Toyota ")).isEqualTo("Toyota");
    assertThat(FieldValues.convert(TEXT, "   ")).isNull();
  }

  @Test
  void textTheDatabaseCantStoreIsRefused() {
    assertThatThrownBy(() -> FieldValues.convert(TEXT, "a\0b"))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("can't be stored");
  }

  @Test
  void textHasALengthLimitPerType() {
    assertThat(FieldValues.convert(TEXT, "x".repeat(500))).isNotNull();
    assertThatThrownBy(() -> FieldValues.convert(TEXT, "x".repeat(501)))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("500");
    assertThat(FieldValues.convert(LONG, "x".repeat(5_000))).isNotNull();
    assertThatThrownBy(() -> FieldValues.convert(LONG, "x".repeat(5_001)))
        .isInstanceOf(ProductRuleViolation.class);
  }

  @Test
  void textMustBeText() {
    assertThatThrownBy(() -> FieldValues.convert(TEXT, 12))
        .isInstanceOf(ProductRuleViolation.class)
        .extracting(e -> ((ProductRuleViolation) e).field())
        .isEqualTo("attributes.f");
  }

  @Test
  void numbersAreExactAndWrittenWithoutTrailingZeros() {
    assertThat(FieldValues.convert(NUMBER, "12.50")).isEqualTo(new BigDecimal("12.5"));
    assertThat(FieldValues.convert(NUMBER, " -3 ")).isEqualTo(new BigDecimal("-3"));
    assertThat(FieldValues.convert(NUMBER, "+7")).isEqualTo(new BigDecimal("7"));
    assertThat(FieldValues.convert(NUMBER, 2018)).isEqualTo(new BigDecimal("2018"));
    assertThat(FieldValues.convert(NUMBER, 9_000_000_000L)).isEqualTo(new BigDecimal("9000000000"));
    assertThat(FieldValues.convert(NUMBER, BigInteger.TEN)).isEqualTo(BigDecimal.TEN);
    assertThat(FieldValues.convert(NUMBER, 0.1)).isEqualTo(new BigDecimal("0.1"));
    assertThat(FieldValues.convert(NUMBER, new BigDecimal("1000")))
        .isEqualTo(new BigDecimal("1000"))
        .extracting(d -> ((BigDecimal) d).scale())
        .isEqualTo(0);
    assertThat(FieldValues.convert(NUMBER, "999999999999999.999999"))
        .isEqualTo(new BigDecimal("999999999999999.999999"));
    assertThat(FieldValues.convert(NUMBER, "")).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "abc",
        "1e3",
        "1,5",
        "12.",
        ".5",
        "0x10",
        "1 000",
        "NaN",
        "1234567890123456789012345678901"
      })
  void refusesTextThatIsNotAPlainDecimal(String text) {
    assertThatThrownBy(() -> FieldValues.convert(NUMBER, text))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("must be a number");
  }

  @Test
  void numbersHaveAtMostSixDecimalsAndStayBelowTenToTheFifteen() {
    assertThat(FieldValues.convert(NUMBER, "0.000001")).isNotNull();
    assertThatThrownBy(() -> FieldValues.convert(NUMBER, "0.0000001"))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("6 decimal places");
    assertThatThrownBy(() -> FieldValues.convert(NUMBER, "1000000000000000"))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("smaller than");
    assertThatThrownBy(() -> FieldValues.convert(NUMBER, -1e15))
        .isInstanceOf(ProductRuleViolation.class);
    assertThatThrownBy(() -> FieldValues.convert(NUMBER, Double.NaN))
        .isInstanceOf(ProductRuleViolation.class);
    assertThatThrownBy(() -> FieldValues.convert(NUMBER, true))
        .isInstanceOf(ProductRuleViolation.class);
  }

  @Test
  void yesNoAcceptsBooleansAndTheirWords() {
    assertThat(FieldValues.convert(YES_NO, true)).isEqualTo(true);
    assertThat(FieldValues.convert(YES_NO, " Yes ")).isEqualTo(true);
    assertThat(FieldValues.convert(YES_NO, "FALSE")).isEqualTo(false);
    assertThat(FieldValues.convert(YES_NO, "no")).isEqualTo(false);
    assertThatThrownBy(() -> FieldValues.convert(YES_NO, "maybe"))
        .isInstanceOf(ProductRuleViolation.class);
    assertThatThrownBy(() -> FieldValues.convert(YES_NO, 1))
        .isInstanceOf(ProductRuleViolation.class);
  }

  @Test
  void datesAreRealIsoDates() {
    assertThat(FieldValues.convert(DATE, " 2024-02-29 ")).isEqualTo("2024-02-29");
    for (String bad : List.of("2025-02-29", "2025-13-01", "2025-02-30", "31/03/2025", "2025-3-1")) {
      assertThatThrownBy(() -> FieldValues.convert(DATE, bad))
          .as(bad)
          .isInstanceOf(ProductRuleViolation.class);
    }
    assertThat(FieldValues.convert(DATE, "")).isNull();
  }

  @Test
  void aChoiceIsStoredAsTheTemplateWritesIt() {
    assertThat(FieldValues.convert(FUEL, " petrol ")).isEqualTo("Petrol");
    assertThatThrownBy(() -> FieldValues.convert(FUEL, "Hydrogen"))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("Petrol, Diesel");
    assertThatThrownBy(() -> FieldValues.convert(FUEL, List.of("Petrol")))
        .isInstanceOf(ProductRuleViolation.class);
  }

  @Test
  void aLongChoiceListIsShortenedInTheMessage() {
    String[] many = new String[15];
    for (int i = 0; i < many.length; i++) {
      many[i] = "C" + i;
    }
    assertThatThrownBy(() -> FieldValues.convert(field(FieldType.CHOICE, many), "nope"))
        .hasMessageContaining("and 5 more");
  }

  @Test
  void severalChoicesAreDedupedAndKeptInTemplateOrder() {
    assertThat(FieldValues.convert(AMENITIES, List.of("kitchen", "Wi-Fi", "WI-FI", " ")))
        .isEqualTo(List.of("Wi-Fi", "Kitchen"));
    assertThat(FieldValues.convert(AMENITIES, "tv")).isEqualTo(List.of("TV"));
    assertThat(FieldValues.convert(AMENITIES, List.of())).isNull();
    assertThatThrownBy(() -> FieldValues.convert(AMENITIES, List.of("Pool")))
        .isInstanceOf(ProductRuleViolation.class);
    assertThatThrownBy(() -> FieldValues.convert(AMENITIES, List.of(1)))
        .isInstanceOf(ProductRuleViolation.class);
  }
}
