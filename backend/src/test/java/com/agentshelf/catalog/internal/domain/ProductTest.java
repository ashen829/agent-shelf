package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProductTest {

  private static final Money PRICE = new Money(new BigDecimal("4.50"), new CurrencyCode("LKR"));

  private static ProductDetails details(String sku) {
    return new ProductDetails(sku, "PVC pipe 20 mm", null, "Pipes", "m", PRICE, 100, null, null);
  }

  @Test
  void trimsTextAndTurnsBlankOptionalFieldsIntoNothing() {
    ProductDetails d =
        new ProductDetails("  PVC-20 ", "  PVC pipe  ", "   ", " Pipes ", "", PRICE, 0, null, null);

    assertThat(d.sku()).isEqualTo("PVC-20");
    assertThat(d.name()).isEqualTo("PVC pipe");
    assertThat(d.description()).isNull();
    assertThat(d.category()).isEqualTo("Pipes");
    assertThat(d.unit()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"PVC-20", "a", "ABC.123/x_y-z", "9"})
  void acceptsValidSkus(String sku) {
    assertThat(details(sku).sku()).isEqualTo(sku);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "PVC 20", "-PVC", "PVC#20", "ಎ123"})
  void rejectsInvalidSkus(String sku) {
    assertThatThrownBy(() -> details(sku)).isInstanceOf(DomainException.class);
  }

  @Test
  void rejectsTooLongSkuAndNegativeStock() {
    assertThatThrownBy(() -> details("A".repeat(65))).isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> new ProductDetails("A", "B", null, null, null, PRICE, -1, null, null))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void startsActiveAndCanBeArchivedAndRestored() {
    Product product = new Product(UUID.randomUUID(), details("PVC-20"), Instant.now());
    assertThat(product.status()).isEqualTo(ProductStatus.ACTIVE);

    product.archive();
    assertThat(product.status()).isEqualTo(ProductStatus.ARCHIVED);

    product.restore();
    assertThat(product.status()).isEqualTo(ProductStatus.ACTIVE);
  }

  @Test
  void currencyCannotChange() {
    Product product = new Product(UUID.randomUUID(), details("PVC-20"), Instant.now());
    Money dollars = new Money(new BigDecimal("1"), new CurrencyCode("USD"));

    assertThatThrownBy(() ->
            product.update(
                new ProductDetails("PVC-20", "Pipe", null, null, null, dollars, 1, null, null)))
        .isInstanceOf(DomainException.class);
  }

  private static ProductDetails minimum(@Nullable Integer minOrderQty) {
    return new ProductDetails("PVC-20", "Pipe", null, null, null, PRICE, 1, minOrderQty, null);
  }

  @Test
  void aMinimumOfOneIsNoMinimumAndOthersAreBounded() {
    assertThat(minimum(null).minOrderQty()).isNull();
    assertThat(minimum(1).minOrderQty()).isNull();
    assertThat(minimum(100).minOrderQty()).isEqualTo(100);
    assertThat(minimum(100).withCategory("Pipes").minOrderQty()).isEqualTo(100);
    for (int wrong : new int[] {-5, 0, ProductDetails.MAX_MIN_ORDER_QTY + 1}) {
      assertThatThrownBy(() -> minimum(wrong))
          .isInstanceOf(ProductRuleViolation.class)
          .satisfies(e -> assertThat(((ProductRuleViolation) e).field()).isEqualTo("minOrderQty"));
    }
  }

  @Test
  void aChangedMinimumIsAChange() {
    Product product =
        new Product(java.util.UUID.randomUUID(), minimum(null), java.time.Instant.now());

    assertThat(product.hasDetails(minimum(10))).isFalse();
    product.update(minimum(10));
    assertThat(product.minOrderQty()).isEqualTo(10);
    assertThat(product.hasDetails(minimum(10))).isTrue();
  }

  private static ProductDetails group(@Nullable String variantGroup) {
    return new ProductDetails("PVC-20", "Pipe", null, null, null, PRICE, 1, null, variantGroup);
  }

  @Test
  void aVariantGroupIsAShortTextWithSingleSpaces() {
    assertThat(group("  PVC   pipe ").variantGroup()).isEqualTo("PVC pipe");
    assertThat(group("  ").variantGroup()).isNull();
    assertThat(group("Pipe").withCategory("Pipes").variantGroup()).isEqualTo("Pipe");
    assertThatThrownBy(() -> group("x".repeat(101)))
        .isInstanceOf(ProductRuleViolation.class)
        .satisfies(e -> assertThat(((ProductRuleViolation) e).field()).isEqualTo("variantGroup"));
  }
}
