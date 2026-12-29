package com.agentshelf.catalog.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.ProductVariants;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductAttributes;
import com.agentshelf.catalog.internal.domain.ProductDetails;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ProductVariantsReaderTest {

  private static final List<FieldDefinition> FIELDS =
      List.of(
          field("notes", FieldType.LONG_TEXT, null),
          field("brand", FieldType.TEXT, null),
          field("size", FieldType.CHOICE, null, "S", "M", "L"),
          field("weight", FieldType.NUMBER, "kg"),
          field("lined", FieldType.YES_NO, null),
          field("colour", FieldType.TEXT, null));

  private static FieldDefinition field(
      String key, FieldType type, @Nullable String unit, String... choices) {
    return new FieldDefinition(key, key, type, unit, false, List.of(choices), true);
  }

  private static Product shirt(String name, Map<String, Object> values) {
    Product p =
        new Product(
            UUID.randomUUID(),
            new ProductDetails(
                "S-" + name,
                name,
                null,
                "Shirts",
                null,
                new Money(new BigDecimal("5"), new CurrencyCode("LKR")),
                1,
                null,
                "Shirt"),
            Instant.now());
    p.setAttributes(ProductAttributes.check(values, FIELDS, false));
    return p;
  }

  private static List<List<String>> values(ProductVariants v) {
    return v.items().stream().map(ProductVariants.Variant::values).toList();
  }

  @Test
  void ordersChoicesAsListedAndNumbersBySizeWithMissingValuesLast() {
    ProductVariants v =
        ProductVariantsReader.describe(
            List.of(
                shirt("d", Map.of("notes", "x", "brand", "A", "weight", "1")),
                shirt("a", Map.of("notes", "y", "brand", "A", "size", "L", "weight", "10")),
                shirt("b", Map.of("size", "L", "weight", "9.5")),
                shirt("c", Map.of("size", "S", "weight", "1"))),
            FIELDS);

    // The brand is the same wherever it is given, and notes are no choice.
    assertThat(v.fields()).containsExactly("size", "weight");
    assertThat(values(v))
        .containsExactly(
            List.of("S", "1 kg"),
            List.of("L", "9.5 kg"),
            List.of("L", "10 kg"),
            List.of("", "1 kg"));
  }

  @Test
  void offersThreeFieldsAtMost() {
    ProductVariants v =
        ProductVariantsReader.describe(
            List.of(
                shirt("a", Map.of("brand", "A", "size", "S", "lined", true, "colour", "red")),
                shirt("b", Map.of("brand", "B", "size", "M", "lined", false, "colour", "blue"))),
            FIELDS);

    assertThat(v.fields()).containsExactly("brand", "size", "lined");
    assertThat(values(v)).containsExactly(List.of("A", "S", "Yes"), List.of("B", "M", "No"));
  }

  @Test
  void listsVariantsByNameWhenNoFieldTellsThemApartAndCutsLongValues() {
    ProductVariants names =
        ProductVariantsReader.describe(List.of(shirt("b", Map.of()), shirt("A", Map.of())), FIELDS);
    assertThat(names.fields()).isEmpty();
    assertThat(names.items().stream().map(ProductVariants.Variant::name)).containsExactly("A", "b");

    ProductVariants cut =
        ProductVariantsReader.describe(
            List.of(
                shirt("a", Map.of("colour", "x".repeat(98) + "😀" + "y".repeat(50))),
                shirt("b", Map.of("colour", "z"))),
            FIELDS);
    assertThat(values(cut)).containsExactly(List.of("x".repeat(98) + "…"), List.of("z"));
  }
}
