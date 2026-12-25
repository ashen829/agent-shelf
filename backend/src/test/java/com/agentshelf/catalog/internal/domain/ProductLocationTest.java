package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProductLocationTest {

  private static ProductLocation at(String name, String lat, String lng) {
    return new ProductLocation(name, new BigDecimal(lat), new BigDecimal(lng));
  }

  @Test
  void keepsSixDecimalPlacesAndACleanName() {
    ProductLocation kandy = at("  Peradeniya Road,\nKandy ", "7.29057249", "80.6337");

    assertThat(kandy.name()).isEqualTo("Peradeniya Road, Kandy");
    assertThat(kandy.latitude()).isEqualByComparingTo("7.290572");
    assertThat(kandy.latitude().scale()).isEqualTo(6);
    assertThat(kandy.longitude()).isEqualByComparingTo("80.633700");
    assertThat(at("Edge", "-90", "180").latitude()).isEqualByComparingTo("-90");
  }

  @ParameterizedTest
  @CsvSource({
    "'', 7, 80, location.name",
    "'   ', 7, 80, location.name",
    "Kandy, 90.000001, 80, location.latitude",
    "Kandy, -91, 80, location.latitude",
    "Kandy, 7, 180.5, location.longitude",
    "Kandy, 7, -181, location.longitude",
    "Kandy, 0, 0, location.latitude",
  })
  void refusesLocationsThatCannotBeRight(String name, String lat, String lng, String field) {
    assertThatThrownBy(() -> at(name, lat, lng))
        .isInstanceOfSatisfying(
            ProductRuleViolation.class, e -> assertThat(e.field()).isEqualTo(field));
  }

  @Test
  void refusesOverlongNames() {
    assertThatThrownBy(() -> at("x".repeat(201), "7", "80"))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("at most 200");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "7.290572, 80.633728 | 7.290572 | 80.633728",
        "7.290572,80.633728 | 7.290572 | 80.633728",
        "  7.290572 80.633728  | 7.290572 | 80.633728",
        "-33.8688°, 151.2093° | -33.8688 | 151.2093",
        "51.5, -0.12 | 51.5 | -0.12",
      })
  void readsCoordinatesAsMapAppsCopyThem(String text, String lat, String lng) {
    BigDecimal[] pair = ProductLocation.parseCoordinates(text, "c");

    assertThat(pair[0]).isEqualByComparingTo(lat);
    assertThat(pair[1]).isEqualByComparingTo(lng);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "7.29", "7.29, ", "Kandy", "7,29 80,63", "7.29; 80.63", "1e3, 2"})
  void refusesTextThatIsNotTwoCoordinates(String text) {
    assertThatThrownBy(() -> ProductLocation.parseCoordinates(text, "location.coordinates"))
        .isInstanceOfSatisfying(
            ProductRuleViolation.class,
            e -> assertThat(e.getMessage()).contains("latitude, longitude"));
  }

  @Test
  void spotsSwappedCoordinates() {
    assertThatThrownBy(() -> ProductLocation.parseCoordinates("151.2093, -33.8688", "c"))
        .isInstanceOf(ProductRuleViolation.class)
        .hasMessageContaining("swapped");
  }
}
