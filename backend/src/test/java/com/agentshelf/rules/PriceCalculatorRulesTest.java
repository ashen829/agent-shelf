package com.agentshelf.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** The supplier's order rules in the calculator: maximum discount, minimum order, areas, expiry. */
class PriceCalculatorRulesTest {

  private static final CurrencyCode LKR = new CurrencyCode("LKR");
  private static final Instant NOW = Instant.parse("2026-12-05T10:15:30Z");
  private static final UUID PIPE = UUID.randomUUID();
  private static final UUID TAPE = UUID.randomUUID();

  private static Money money(String amount) {
    return new Money(new BigDecimal(amount), LKR);
  }

  private static RuleSet rules(
      @Nullable String minimum, @Nullable String discount, int days, String... areas) {
    return new RuleSet(
        minimum == null ? null : money(minimum),
        discount == null ? null : new BigDecimal(discount),
        days,
        List.of(areas));
  }

  private static PriceCalculator.Line pipe(int quantity) {
    return new PriceCalculator.Line(
        PIPE, "PVC-20", money("200"), List.of(new PriceTier(50, money("150"))), null, quantity);
  }

  private static PriceCalculator.Line tape(int quantity) {
    return new PriceCalculator.Line(TAPE, "TAPE-1", money("12.5"), List.of(), null, quantity);
  }

  @Test
  void aTierDeeperThanTheMaximumDiscountIsHeldAtTheLimit() {
    // 150 is 25% off 200; the limit is 20%, so the lowest allowed price is 160.
    PriceQuote quote =
        PriceCalculator.calculate(
            money("200"), List.of(new PriceTier(50, money("150"))), new BigDecimal("20"), 60);

    assertThat(quote.unitPrice()).isEqualTo(money("160"));
    assertThat(quote.total()).isEqualTo(money("9600"));
    assertThat(quote.tierMinQuantity()).isEqualTo(50);
    assertThat(quote.limitedByMaxDiscount()).isTrue();
  }

  @Test
  void aTierWithinTheLimitIsNotTouched() {
    PriceQuote quote =
        PriceCalculator.calculate(
            money("200"), List.of(new PriceTier(50, money("170"))), new BigDecimal("20"), 60);

    assertThat(quote.unitPrice()).isEqualTo(money("170"));
    assertThat(quote.limitedByMaxDiscount()).isFalse();
  }

  @Test
  void aTierExactlyAtTheLimitIsAllowed() {
    PriceQuote quote =
        PriceCalculator.calculate(
            money("200"), List.of(new PriceTier(50, money("160"))), new BigDecimal("20"), 60);

    assertThat(quote.unitPrice()).isEqualTo(money("160"));
    assertThat(quote.limitedByMaxDiscount()).isFalse();
  }

  @Test
  void theBasePriceAloneIsNeverLimited() {
    PriceQuote quote = PriceCalculator.calculate(money("200"), List.of(), new BigDecimal("5"), 1);

    assertThat(quote.unitPrice()).isEqualTo(money("200"));
    assertThat(quote.limitedByMaxDiscount()).isFalse();
  }

  @Test
  void theLowestPriceIsRoundedUpSoItNeverGoesBelowTheLimit() {
    // 0.0125 x 67% = 0.008375, rounded up to 0.0084.
    assertThat(RuleSet.lowestPrice(money("0.0125"), new BigDecimal("33")))
        .isEqualTo(money("0.0084"));
    assertThat(RuleSet.lowestPrice(money("99.99"), new BigDecimal("12.5")))
        .isEqualTo(money("87.4913"));
    assertThat(RuleSet.lowestPrice(money("99.99"), null)).isNull();
  }

  @Test
  void pricesAnOrderLineByLineAndAddsUpTheSubtotal() {
    OrderQuote quote =
        PriceCalculator.order(List.of(pipe(60), tape(4)), RuleSet.defaults(), null, NOW);

    assertThat(quote.lines()).hasSize(2);
    assertThat(quote.lines().get(0).sku()).isEqualTo("PVC-20");
    assertThat(quote.lines().get(0).price().unitPrice()).isEqualTo(money("150"));
    assertThat(quote.lines().get(0).price().total()).isEqualTo(money("9000"));
    assertThat(quote.lines().get(1).price().total()).isEqualTo(money("50"));
    assertThat(quote.subtotal()).isEqualTo(money("9050"));
    assertThat(quote.acceptable()).isTrue();
  }

  @Test
  void anOrderUsesTheMaximumDiscountToo() {
    OrderQuote quote = PriceCalculator.order(List.of(pipe(60)), rules(null, "20", 7), null, NOW);

    assertThat(quote.lines().getFirst().price().unitPrice()).isEqualTo(money("160"));
    assertThat(quote.lines().getFirst().price().limitedByMaxDiscount()).isTrue();
    assertThat(quote.subtotal()).isEqualTo(money("9600"));
  }

  @Test
  void anOrderMustReachTheMinimumOrderValue() {
    RuleSet minimum = rules("5000", null, 7);

    OrderQuote below = PriceCalculator.order(List.of(pipe(24)), minimum, null, NOW);
    OrderQuote exactly = PriceCalculator.order(List.of(pipe(25)), minimum, null, NOW);

    assertThat(below.subtotal()).isEqualTo(money("4800"));
    assertThat(below.meetsMinimum()).isFalse();
    assertThat(below.acceptable()).isFalse();
    assertThat(below.minimumOrder()).isEqualTo(money("5000"));
    assertThat(exactly.subtotal()).isEqualTo(money("5000"));
    assertThat(exactly.meetsMinimum()).isTrue();
  }

  @Test
  void withNoMinimumEveryOrderIsBigEnough() {
    OrderQuote quote = PriceCalculator.order(List.of(tape(1)), RuleSet.defaults(), null, NOW);

    assertThat(quote.minimumOrder()).isNull();
    assertThat(quote.meetsMinimum()).isTrue();
  }

  @Test
  void withNoDeliveryAreasTheSupplierDeliversAnywhere() {
    OrderQuote somewhere =
        PriceCalculator.order(List.of(tape(1)), RuleSet.defaults(), "Jaffna", NOW);
    OrderQuote unknown = PriceCalculator.order(List.of(tape(1)), RuleSet.defaults(), null, NOW);

    assertThat(somewhere.deliversThere()).isTrue();
    assertThat(somewhere.deliveryArea()).isEqualTo("Jaffna");
    assertThat(unknown.deliversThere()).isTrue();
    assertThat(unknown.deliveryArea()).isNull();
  }

  @Test
  void matchesAreasIgnoringLetterCaseAndExtraSpaces() {
    RuleSet areas = rules(null, null, 7, "Colombo", "Kandy City");

    OrderQuote colombo = PriceCalculator.order(List.of(tape(1)), areas, "  colombo ", NOW);
    OrderQuote kandy = PriceCalculator.order(List.of(tape(1)), areas, "KANDY   city", NOW);

    assertThat(colombo.deliversThere()).isTrue();
    assertThat(colombo.deliveryArea()).isEqualTo("Colombo");
    assertThat(kandy.deliveryArea()).isEqualTo("Kandy City");
  }

  @Test
  void refusesAreasTheSupplierDoesNotDeliverToOrNoAreaAtAll() {
    RuleSet areas = rules(null, null, 7, "Colombo");

    OrderQuote galle = PriceCalculator.order(List.of(tape(1)), areas, " Galle ", NOW);
    OrderQuote none = PriceCalculator.order(List.of(tape(1)), areas, "  ", NOW);

    assertThat(galle.deliversThere()).isFalse();
    assertThat(galle.deliveryArea()).isEqualTo("Galle");
    assertThat(galle.acceptable()).isFalse();
    assertThat(none.deliversThere()).isFalse();
    assertThat(none.deliveryArea()).isNull();
  }

  @Test
  void aQuoteExpiresAfterTheSuppliersNumberOfDays() {
    assertThat(PriceCalculator.order(List.of(tape(1)), RuleSet.defaults(), null, NOW).expiresAt())
        .isEqualTo(NOW.plus(Duration.ofDays(7)));
    assertThat(
            PriceCalculator.order(List.of(tape(1)), rules(null, null, 30), null, NOW).expiresAt())
        .isEqualTo(Instant.parse("2027-01-04T10:15:30Z"));
  }

  @Test
  void refusesOrdersWithoutProductsWithTooManyOrWithAProductTwice() {
    assertThatThrownBy(() -> PriceCalculator.order(List.of(), RuleSet.defaults(), null, NOW))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("1 to 50 products");
    List<PriceCalculator.Line> many = new ArrayList<>();
    for (int i = 0; i < 51; i++) {
      many.add(
          new PriceCalculator.Line(UUID.randomUUID(), "S" + i, money("1"), List.of(), null, 1));
    }
    assertThatThrownBy(() -> PriceCalculator.order(many, RuleSet.defaults(), null, NOW))
        .hasMessageContaining("1 to 50 products");
    assertThatThrownBy(
            () -> PriceCalculator.order(List.of(pipe(1), pipe(2)), RuleSet.defaults(), null, NOW))
        .hasMessageContaining("only once");
  }

  @Test
  void refusesOrdersInMixedCurrencies() {
    PriceCalculator.Line euros =
        new PriceCalculator.Line(
            UUID.randomUUID(),
            "EUR-1",
            new Money(BigDecimal.ONE, new CurrencyCode("EUR")),
            List.of(),
            null,
            1);

    assertThatThrownBy(
            () -> PriceCalculator.order(List.of(tape(1), euros), RuleSet.defaults(), null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void checksEachLinesQuantity() {
    assertThatThrownBy(() -> PriceCalculator.order(List.of(tape(0)), RuleSet.defaults(), null, NOW))
        .hasMessageContaining("between 1 and");
  }

  @Test
  void aQuantityBelowTheProductsMinimumMakesTheOrderUnacceptable() {
    for (int quantity : new int[] {19, 20}) {
      OrderQuote order =
          PriceCalculator.order(
              List.of(
                  new PriceCalculator.Line(PIPE, "PVC-20", money("200"), List.of(), 20, quantity),
                  tape(1)),
              RuleSet.defaults(),
              null,
              NOW);

      assertThat(order.lines().getFirst().minimumQuantity()).isEqualTo(20);
      assertThat(order.lines().getFirst().meetsMinimum()).isEqualTo(quantity == 20);
      assertThat(order.lines().getLast().meetsMinimum()).isTrue();
      assertThat(order.acceptable()).isEqualTo(quantity == 20);
    }
  }
}
