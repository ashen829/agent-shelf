package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ColumnMappingTest {

  private static ColumnMapping withLocation(
      @Nullable Integer name,
      @Nullable Integer lat,
      @Nullable Integer lng,
      @Nullable Integer coordinates) {
    return new ColumnMapping(
        0, 1, null, null, null, 2, null, null, null, name, lat, lng, coordinates);
  }

  @Test
  void aLocationNeedsANameAndEitherBothCoordinatesOrOneCoordinatesColumn() {
    assertThatCode(() -> withLocation(3, 4, 5, null).validate(6)).doesNotThrowAnyException();
    assertThatCode(() -> withLocation(3, null, null, 4).validate(6)).doesNotThrowAnyException();
    assertThatCode(() -> withLocation(null, null, null, null).validate(6))
        .doesNotThrowAnyException();

    assertThatThrownBy(() -> withLocation(null, 3, 4, null).validate(6))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("location name column");
    assertThatThrownBy(() -> withLocation(3, null, null, null).validate(6))
        .hasMessageContaining("either latitude and longitude");
    assertThatThrownBy(() -> withLocation(3, 4, 5, 2).validate(6))
        .hasMessageContaining("either latitude and longitude");
    assertThatThrownBy(() -> withLocation(3, 4, null, 5).validate(6))
        .hasMessageContaining("both a latitude and a longitude");
  }

  @Test
  void locationColumnsMustExistAndNotBeShared() {
    assertThatThrownBy(() -> withLocation(3, 4, 9, null).validate(6))
        .hasMessageContaining("doesn't exist");
    assertThatThrownBy(() -> withLocation(3, 3, 4, null).validate(6))
        .hasMessageContaining("only be used for one field");
  }

  @Test
  void theMinimumOrderColumnIsCheckedLikeTheOthers() {
    ColumnMapping shared =
        new ColumnMapping(0, 1, null, null, null, 2, null, 2, null, null, null, null, null);
    assertThatThrownBy(() -> shared.validate(6)).hasMessageContaining("only be used for one field");
  }
}
