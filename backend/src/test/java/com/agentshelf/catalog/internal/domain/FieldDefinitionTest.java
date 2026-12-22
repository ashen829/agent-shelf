package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FieldDefinitionTest {

  private static FieldDefinition text(String key) {
    return new FieldDefinition(key, "Label", FieldType.TEXT, null, false, List.of());
  }

  @ParameterizedTest
  @ValueSource(strings = {"make", "fuel_type", "a", "year2", "x_1_y"})
  void acceptsLowerCaseKeys(String key) {
    assertThatCode(() -> text(key)).doesNotThrowAnyException();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "Make",
        "1year",
        "_make",
        "fuel-type",
        "fuel type",
        "année",
        "a1234567890123456789012345678901234567890"
      })
  void refusesOtherKeys(String key) {
    assertThatThrownBy(() -> text(key)).isInstanceOf(DomainException.class);
  }

  @Test
  void trimsTextAndTurnsABlankUnitIntoNone() {
    FieldDefinition field =
        new FieldDefinition(" mileage ", "  Mileage ", FieldType.NUMBER, "  ", true, List.of());

    assertThat(field.key()).isEqualTo("mileage");
    assertThat(field.label()).isEqualTo("Mileage");
    assertThat(field.unit()).isNull();
  }

  @Test
  void aLabelIsRequiredAndAtMost100Characters() {
    assertThatThrownBy(() -> new FieldDefinition("a", " ", FieldType.TEXT, null, false, List.of()))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(
            () -> new FieldDefinition("a", "x".repeat(101), FieldType.TEXT, null, false, List.of()))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void onlyNumberFieldsHaveAUnit() {
    assertThatCode(() -> new FieldDefinition("a", "A", FieldType.NUMBER, "km", false, List.of()))
        .doesNotThrowAnyException();
    assertThatThrownBy(() -> new FieldDefinition("a", "A", FieldType.TEXT, "km", false, List.of()))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("unit");
    assertThatThrownBy(
            () -> new FieldDefinition("a", "A", FieldType.NUMBER, "x".repeat(31), false, List.of()))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void choiceFieldsNeedBetweenOneAndAHundredChoices() {
    assertThatThrownBy(
            () -> new FieldDefinition("a", "A", FieldType.CHOICE, null, false, List.of()))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("choices");
    List<String> tooMany = Stream.iterate(1, i -> i + 1).limit(101).map(String::valueOf).toList();
    assertThatThrownBy(
            () -> new FieldDefinition("a", "A", FieldType.MULTI_CHOICE, null, false, tooMany))
        .isInstanceOf(DomainException.class);
    assertThatCode(() ->
            new FieldDefinition(
                "a",
                "A",
                FieldType.CHOICE,
                null,
                false,
                Stream.iterate(1, i -> i + 1).limit(100).map(String::valueOf).toList()))
        .doesNotThrowAnyException();
  }

  @Test
  void choicesAreTrimmedAndCantRepeatIgnoringCase() {
    FieldDefinition field =
        new FieldDefinition("a", "A", FieldType.CHOICE, null, false, List.of(" Red ", "Blue"));
    assertThat(field.choices()).containsExactly("Red", "Blue");

    assertThatThrownBy(() ->
            new FieldDefinition("a", "A", FieldType.CHOICE, null, false, List.of("Red", "red")))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("twice");
  }

  @Test
  void aChoiceCantBeEmptyOrTooLong() {
    assertThatThrownBy(
            () -> new FieldDefinition("a", "A", FieldType.CHOICE, null, false, List.of("Red", " ")))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(() ->
            new FieldDefinition("a", "A", FieldType.CHOICE, null, false, List.of("x".repeat(101))))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void otherTypesCantHaveChoices() {
    assertThatThrownBy(
            () -> new FieldDefinition("a", "A", FieldType.TEXT, null, false, List.of("Red")))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void dropsControlCharactersFromLabelsAndChoices() {
    FieldDefinition field =
        new FieldDefinition(
            "fuel",
            "Fuel\ttype\n",
            FieldType.CHOICE,
            null,
            false,
            List.of("Pet\u0000rol", "Diesel\r"));

    assertThat(field.label()).isEqualTo("Fueltype");
    assertThat(field.choices()).containsExactly("Petrol", "Diesel");
  }
}
