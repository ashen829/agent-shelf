package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.ProductVariants;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/** The variants of a product, and what they differ in (ADR 0040). */
@Component
public class ProductVariantsReader {

  static final int MAX_VARIANTS = 50;
  static final int MAX_FIELDS = 3;
  private static final int MAX_VALUE = 100;

  private final ProductRepository products;

  ProductVariantsReader(ProductRepository products) {
    this.products = products;
  }

  /**
   * The product and its active variants; null if it has none.
   *
   * @param visible the fields of its category that may be shown, in template order
   */
  public @Nullable ProductVariants of(Product product, List<FieldDefinition> visible) {
    UUID key = product.variantKey();
    if (key == null) {
      return null;
    }
    List<Product> group =
        products.variants(product.supplierId(), key, product.id(), Limit.of(MAX_VARIANTS));
    return group.size() < 2 ? null : describe(group, visible);
  }

  static ProductVariants describe(List<Product> group, List<FieldDefinition> visible) {
    List<FieldDefinition> differing =
        visible.stream()
            .filter(f -> f.type() != FieldType.LONG_TEXT)
            .filter(f ->
                group.stream()
                        .map(p -> p.attributes().toApi().get(f.key()))
                        .filter(Objects::nonNull)
                        .distinct()
                        .count()
                    > 1)
            .limit(MAX_FIELDS)
            .toList();
    Comparator<Product> order = (a, b) -> 0;
    for (FieldDefinition f : differing) {
      order = order.thenComparing(p -> value(f, p), Comparator.nullsLast(byType(f)));
    }
    order = order.thenComparing(Product::name, String.CASE_INSENSITIVE_ORDER);
    return new ProductVariants(
        differing.stream().map(FieldDefinition::label).toList(),
        group.stream()
            .sorted(order.thenComparing(Product::sku))
            .map(p ->
                new ProductVariants.Variant(
                    p.id(),
                    p.sku(),
                    p.name(),
                    differing.stream().map(f -> text(f, value(f, p))).toList()))
            .toList());
  }

  private static @Nullable Object value(FieldDefinition f, Product p) {
    return p.attributes().toApi().get(f.key());
  }

  /** Numbers by size and choices as the supplier lists them: S, M, L and not L, M, S. */
  private static Comparator<Object> byType(FieldDefinition f) {
    return switch (f.type()) {
      case NUMBER -> Comparator.comparing(v -> new BigDecimal(v.toString()));
      case CHOICE -> Comparator.comparingInt(v -> f.choices().indexOf(v.toString()));
      default -> Comparator.comparing(v -> v.toString().toLowerCase(Locale.ROOT));
    };
  }

  private static String text(FieldDefinition f, @Nullable Object value) {
    String text =
        switch (value) {
          case null -> "";
          case Boolean yes -> yes ? "Yes" : "No";
          case List<?> several ->
              several.stream().map(String::valueOf).collect(Collectors.joining(", "));
          default -> f.unit() == null ? value.toString() : value + " " + f.unit();
        };
    if (text.length() <= MAX_VALUE) {
      return text;
    }
    // Never half of a surrogate pair.
    int end = Character.isHighSurrogate(text.charAt(MAX_VALUE - 2)) ? MAX_VALUE - 2 : MAX_VALUE - 1;
    return text.substring(0, end) + "…";
  }
}
