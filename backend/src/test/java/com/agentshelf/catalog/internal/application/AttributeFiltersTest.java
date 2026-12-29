package com.agentshelf.catalog.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.catalog.internal.application.AttributeFilter.ContainsAny;
import com.agentshelf.catalog.internal.application.AttributeFilter.Range;
import com.agentshelf.catalog.internal.application.AttributeFilter.TextIn;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.shared.DomainException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class AttributeFiltersTest {

  private static final List<FieldDefinition> VEHICLES =
      List.of(
          new FieldDefinition("make", "Make", FieldType.TEXT, null, false, List.of()),
          new FieldDefinition("year", "Year", FieldType.NUMBER, null, false, List.of()),
          new FieldDefinition("auto", "Automatic", FieldType.YES_NO, null, false, List.of()),
          new FieldDefinition("sold", "Sold on", FieldType.DATE, null, false, List.of()),
          new FieldDefinition(
              "fuel", "Fuel", FieldType.CHOICE, null, false, List.of("Petrol", "Diesel")),
          new FieldDefinition(
              "extras",
              "Extras",
              FieldType.MULTI_CHOICE,
              null,
              false,
              List.of("Roof \"rack\"", "Tow bar")));

  private static List<AttributeFilter> parse(Object... pairs) {
    Map<String, @Nullable Object> raw = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      raw.put((String) pairs[i], pairs[i + 1]);
    }
    return AttributeFilters.parse("Vehicles", raw, VEHICLES);
  }

  @Test
  void exactValuesBecomeContainmentInTheStoredForm() {
    assertThat(parse("fuel", "diesel"))
        .containsExactly(new ContainsAny(List.of("{\"fuel\":\"Diesel\"}")));
    assertThat(parse("year", "2018.0"))
        .containsExactly(new ContainsAny(List.of("{\"year\":2018}")));
    assertThat(parse("auto", "yes")).containsExactly(new ContainsAny(List.of("{\"auto\":true}")));
    assertThat(parse("sold", "2025-03-31"))
        .containsExactly(new ContainsAny(List.of("{\"sold\":\"2025-03-31\"}")));
  }

  @Test
  void aListMeansAnyOfTheseChoices() {
    assertThat(parse("fuel", List.of("petrol", "Diesel")))
        .containsExactly(
            new ContainsAny(List.of("{\"fuel\":\"Petrol\"}", "{\"fuel\":\"Diesel\"}")));
    assertThat(parse("extras", "tow bar"))
        .containsExactly(new ContainsAny(List.of("{\"extras\":[\"Tow bar\"]}")));
    assertThat(parse("extras", List.of("roof \"RACK\"")))
        .containsExactly(new ContainsAny(List.of("{\"extras\":[\"Roof \\\"rack\\\"\"]}")));
  }

  @Test
  void aListOfNumbersDatesOrYesAndNoMeansAnyOfThem() {
    assertThat(parse("year", List.of("2018", 2020)))
        .containsExactly(new ContainsAny(List.of("{\"year\":2018}", "{\"year\":2020}")));
    assertThat(parse("auto", List.of("true", "false")))
        .containsExactly(new ContainsAny(List.of("{\"auto\":true}", "{\"auto\":false}")));
  }

  @Test
  void textMatchesTheWholeValueIgnoringCase() {
    assertThat(parse("make", " Toyota ")).containsExactly(new TextIn("make", List.of("toyota")));
    assertThat(parse("make", List.of("Toyota", "BMW")))
        .containsExactly(new TextIn("make", List.of("toyota", "bmw")));
  }

  @Test
  void rangesUseBoundVariablesNotTextInThePath() {
    Range both = (Range) parse("year", Map.of("min", 2018, "max", "2022")).get(0);
    assertThat(both.path()).isEqualTo("$.\"year\" ? (@ >= $min && @ <= $max)");
    assertThat(both.variables()).isEqualTo("{\"min\":2018,\"max\":2022}");

    Map<String, Object> from = new HashMap<>();
    from.put("min", "2025-01-01");
    Range dates = (Range) parse("sold", from).get(0);
    assertThat(dates.path()).isEqualTo("$.\"sold\" ? (@ >= $min)");
    assertThat(dates.variables()).isEqualTo("{\"min\":\"2025-01-01\"}");

    Range upTo = (Range) parse("year", Map.of("max", 1999)).get(0);
    assertThat(upTo.path()).isEqualTo("$.\"year\" ? (@ <= $max)");
  }

  @Test
  void explainsAnUnknownFieldByListingTheValidOnes() {
    assertThatThrownBy(() -> parse("colour", "red"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("has no field \"colour\"")
        .hasMessageContaining("make, year, auto, sold, fuel, extras");
  }

  @Test
  void refusesValuesThatDoNotFitTheField() {
    assertThatThrownBy(() -> parse("year", "old")).isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> parse("fuel", "Hydrogen")).isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> parse("year", List.of(2018, "old")))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> parse("fuel", List.of())).hasMessageContaining("1 to 100");
    assertThatThrownBy(() -> parse("make", Map.of("min", "A"))).hasMessageContaining("range");
    assertThatThrownBy(() -> parse("year", Map.of("from", 1))).hasMessageContaining("min and max");
    assertThatThrownBy(() -> parse("year", Map.of())).hasMessageContaining("min, a max");
    assertThatThrownBy(() -> parse("year", Map.of("min", 2022, "max", 2018)))
        .hasMessageContaining("larger than its max");
    assertThatThrownBy(() -> parse("year", " ")).hasMessageContaining("needs a value");
    Map<String, @Nullable Object> nothing = new HashMap<>();
    nothing.put("year", null);
    assertThatThrownBy(() -> AttributeFilters.parse("Vehicles", nothing, VEHICLES))
        .hasMessageContaining("needs a value");
  }

  @Test
  void allowsAtMostTenFilters() {
    Map<String, @Nullable Object> raw = new HashMap<>();
    for (int i = 0; i < 11; i++) {
      raw.put("k" + i, "x");
    }
    assertThatThrownBy(() -> AttributeFilters.parse("Vehicles", raw, VEHICLES))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("at most 10");
  }

  @Test
  void aCategoryWithoutFieldsHasNothingToFilterBy() {
    assertThatThrownBy(() -> AttributeFilters.parse("Pipes", Map.of("size", "20"), List.of()))
        .hasMessageContaining("has no fields to filter by");
  }
}
