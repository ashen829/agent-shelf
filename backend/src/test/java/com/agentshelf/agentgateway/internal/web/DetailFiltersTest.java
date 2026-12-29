package com.agentshelf.agentgateway.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DetailFiltersTest {

  private static Map<String, @Nullable Object> parse(String... filters) {
    return DetailFilters.parse(filters);
  }

  @Test
  void theSameKeyAgainAddsAValueAndMinAndMaxMakeARange() {
    assertThat(parse("size:25", "size:1,5", "year.min:2018", "year.max:2022", "note:a:b"))
        .isEqualTo(
            Map.of(
                "size", List.of("25", "1,5"),
                "year", Map.of("min", "2018", "max", "2022"),
                "note", List.of("a:b")));
    assertThat(DetailFilters.parse(null)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"size", "size:", ":25", "Size:25", "size.mid:2", "", "a b:1"})
  void anythingElseIsRefused(String filter) {
    assertThatThrownBy(() -> parse(filter)).isInstanceOf(DomainException.class);
  }

  @Test
  void valuesAndARangeOfOneFieldOrTooManyValuesAreRefused() {
    assertThatThrownBy(() -> parse("size:1", "size.min:2")).hasMessageContaining("not both");
    assertThatThrownBy(
            () -> DetailFilters.parse(Collections.nCopies(51, "a:b").toArray(String[]::new)))
        .hasMessageContaining("at most 50");
  }
}
