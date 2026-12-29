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
  void suggestsALocationOnlyInAShapeTheImportAccepts() {
    ColumnMapping pair =
        HeaderMatcher.suggest(List.of("SKU", "Name", "Price", "City", "Lat", "Lng", "GPS"));
    assertThat(pair.locationName()).isEqualTo(3);
    assertThat(pair.latitude()).isEqualTo(4);
    assertThat(pair.longitude()).isEqualTo(5);
    assertThat(pair.coordinates()).isNull();

    ColumnMapping one = HeaderMatcher.suggest(List.of("SKU", "Name", "Price", "Location", "GPS"));
    assertThat(one.locationName()).isEqualTo(3);
    assertThat(one.coordinates()).isEqualTo(4);

    // A place name alone, or one coordinate, can't make a location: suggest nothing.
    ColumnMapping cityOnly = HeaderMatcher.suggest(List.of("SKU", "Name", "Price", "City", "Lat"));
    assertThat(cityOnly.hasLocation()).isFalse();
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

  @ParameterizedTest
  @ValueSource(strings = {"MOQ", "Min. order qty", "Minimum Order Quantity", "Min Qty"})
  void findsTheMinimumOrderColumnAndLeavesTheStockAlone(String header) {
    ColumnMapping m = HeaderMatcher.suggest(List.of("SKU", "Name", "Price", header, "Qty"));

    assertThat(m.minOrderQty()).isEqualTo(3);
    assertThat(m.stockQty()).isEqualTo(4);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Variant group", "Variant of", "Parent SKU", "item_group_id"})
  void findsTheVariantGroupAndLeavesTheSkuAlone(String header) {
    ColumnMapping m = HeaderMatcher.suggest(List.of(header, "SKU", "Name", "Price"));

    assertThat(m.variantGroup()).isZero();
    assertThat(m.sku()).isEqualTo(1);
  }
}
