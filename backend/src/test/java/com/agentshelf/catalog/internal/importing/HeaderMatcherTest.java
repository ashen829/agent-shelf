package com.agentshelf.catalog.internal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.internal.domain.ColumnMapping;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HeaderMatcherTest {

  @Test
  void matchesCommonHeaderNamesIgnoringCaseAndPunctuation() {
    ColumnMapping m =
        HeaderMatcher.suggest(
            List.of("Item Code", "Product Name", "Unit Price (LKR)", "UOM", "Qty", "Notes"));

    assertThat(m.sku()).isEqualTo(0);
    assertThat(m.name()).isEqualTo(1);
    assertThat(m.price()).isNull();
    assertThat(m.unit()).isEqualTo(3);
    assertThat(m.stockQty()).isEqualTo(4);
    assertThat(m.description()).isNull();
  }

  @Test
  void usesEachColumnOnlyOnce() {
    ColumnMapping m = HeaderMatcher.suggest(List.of("SKU", "Item", "Price"));

    assertThat(m.sku()).isEqualTo(0);
    assertThat(m.name()).isEqualTo(1);
    assertThat(m.price()).isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Qty On Hand",
        "Quantity on hand",
        "Stock on hand",
        "Qty Available",
        "Stock Level"
      })
  void findsTheStockColumnUnderItsCommonNames(String header) {
    ColumnMapping m = HeaderMatcher.suggest(List.of("SKU", "Name", "Price", header));

    assertThat(m.stockQty()).isEqualTo(3);
  }
}
