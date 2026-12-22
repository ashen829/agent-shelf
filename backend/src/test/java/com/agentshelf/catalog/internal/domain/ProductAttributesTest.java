package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ProductAttributesTest {

  private static final FieldDefinition MAKE =
      new FieldDefinition("make", "Make", FieldType.TEXT, null, true, List.of());
  private static final FieldDefinition YEAR =
      new FieldDefinition("year", "Year", FieldType.NUMBER, null, false, List.of());
  private static final FieldDefinition FUEL =
      new FieldDefinition(
          "fuel", "Fuel", FieldType.CHOICE, null, false, List.of("Petrol", "Diesel"));
  private static final List<FieldDefinition> VEHICLES = List.of(MAKE, YEAR, FUEL);

  private static Map<String, @Nullable Object> values(@Nullable Object... pairs) {
    Map<String, @Nullable Object> map = new HashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      map.put(String.valueOf(pairs[i]), pairs[i + 1]);
    }
    return map;
  }

  @Test
  void checksEveryValueAndKeepsTemplateOrder() {
    ProductAttributes checked =
        ProductAttributes.check(
            values("fuel", "diesel", "year", "2018", "make", " Toyota "), VEHICLES, true);

    assertThat(checked.toApi())
        .containsExactly(
            Map.entry("make", "Toyota"), Map.entry("year", "2018"), Map.entry("fuel", "Diesel"));
  }

  @Test
  void refusesAKeyTheTemplateDoesNotHave() {
    assertThatThrownBy(
            () -> ProductAttributes.check(values("make", "A", "colour", "red"), VEHICLES, true))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("\"colour\"")
        .extracting(e -> ((ProductRuleViolation) e).field())
        .isEqualTo("attributes");
  }

  @Test
  void requiredFieldsMustHaveAValueOnlyWhenAsked() {
    assertThatThrownBy(() -> ProductAttributes.check(values("year", 2018), VEHICLES, true))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessage("Make is required.")
        .extracting(e -> ((ProductRuleViolation) e).field())
        .isEqualTo("attributes.make");
    assertThatThrownBy(() -> ProductAttributes.check(values("make", "  "), VEHICLES, true))
        .isInstanceOf(ProductRuleViolation.class);

    assertThat(ProductAttributes.check(values("year", 2018), VEHICLES, false).toApi())
        .containsOnlyKeys("year");
  }

  @Test
  void aProductWithoutFieldsCanHaveNoValues() {
    assertThat(ProductAttributes.check(values(), List.of(), true))
        .isEqualTo(ProductAttributes.EMPTY);
    assertThat(ProductAttributes.check(values("make", null), List.of(), true))
        .isEqualTo(ProductAttributes.EMPTY);
    assertThatThrownBy(() -> ProductAttributes.check(values("make", "A"), List.of(), true))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("category");
  }

  @Test
  void keepsOnlyTheValuesThatFitAnotherTemplate() {
    ProductAttributes car =
        ProductAttributes.check(
            values("make", "Toyota", "year", 2018, "fuel", "Petrol"), VEHICLES, true);
    List<FieldDefinition> boats =
        List.of(
            new FieldDefinition("make", "Builder", FieldType.TEXT, null, false, List.of()),
            new FieldDefinition("year", "Year", FieldType.TEXT, null, false, List.of()),
            new FieldDefinition(
                "fuel", "Fuel", FieldType.CHOICE, null, false, List.of("Diesel", "Sail")));

    ProductAttributes kept = car.retainFor(boats);

    // make fits; year was a number and is now text; Petrol is not a choice there.
    assertThat(kept.toApi()).containsExactly(Map.entry("make", "Toyota"));
    assertThat(car.retainFor(List.of())).isEqualTo(ProductAttributes.EMPTY);
    assertThat(car.retainFor(VEHICLES)).isEqualTo(car);
  }

  @Test
  void survivesTheDatabaseExactly() {
    List<FieldDefinition> template =
        List.of(
            YEAR,
            new FieldDefinition("ok", "OK", FieldType.YES_NO, null, false, List.of()),
            new FieldDefinition(
                "tags", "Tags", FieldType.MULTI_CHOICE, null, false, List.of("A \"quoted\"", "B")),
            new FieldDefinition("day", "Day", FieldType.DATE, null, false, List.of()));
    ProductAttributes original =
        ProductAttributes.check(
            values(
                "year",
                "999999999999999.999999",
                "ok",
                false,
                "tags",
                List.of("B", "a \"QUOTED\""),
                "day",
                "2025-03-31"),
            template,
            true);

    ProductAttributes read = ProductAttributes.fromJson(original.toJson());

    assertThat(read).isEqualTo(original);
    assertThat(read.get("year")).isEqualTo(new BigDecimal("999999999999999.999999"));
    assertThat(read.toApi().get("year")).isEqualTo("999999999999999.999999");
    assertThat(read.toApi().get("tags")).isEqualTo(List.of("A \"quoted\"", "B"));
    assertThat(original.toJson()).contains("\"year\":999999999999999.999999");
  }

  @Test
  void writesWholeNumbersWithoutAnExponent() {
    ProductAttributes values =
        ProductAttributes.check(values("year", "2000.00"), List.of(YEAR), true);

    assertThat(values.toJson()).isEqualTo("{\"year\":2000}");
    assertThat(values.toApi().get("year")).isEqualTo("2000");
  }
}
