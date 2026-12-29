package com.agentshelf.chat.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.DomainException;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SuggestedItemTest {

  @ParameterizedTest
  @ValueSource(ints = {-1, 0, PriceCalculator.MAX_QUANTITY + 1})
  void refusesAQuantityNobodyCanAskFor(int quantity) {
    assertThatThrownBy(() -> new SuggestedItem(1, quantity)).isInstanceOf(DomainException.class);
  }

  @Test
  void aRequestHasOneToTenProductsEachOnce() {
    List<SuggestedItem> ten =
        IntStream.rangeClosed(1, 10).mapToObj(i -> new SuggestedItem(i, 1)).toList();
    assertThat(SuggestedItem.checked(ten)).isEqualTo(ten);

    List<SuggestedItem> eleven =
        IntStream.rangeClosed(1, 11).mapToObj(i -> new SuggestedItem(i, 1)).toList();
    List<SuggestedItem> twice = List.of(new SuggestedItem(1, 1), new SuggestedItem(1, 2));
    for (List<SuggestedItem> refused : List.of(eleven, twice, List.<SuggestedItem>of())) {
      assertThatThrownBy(() -> SuggestedItem.checked(refused)).isInstanceOf(DomainException.class);
    }
  }
}
