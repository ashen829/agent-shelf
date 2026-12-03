package com.agentshelf.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class PriceCalculatorTest {

  private static final CurrencyCode LKR = new CurrencyCode("LKR");
  private static final Money BASE = money("185.50");
  private static final List<PriceTier> TIERS =
      List.of(new PriceTier(50, money("170")), new PriceTier(200, money("150.25")));

  private static Money money(String amount) {
    return new Money(new BigDecimal(amount), LKR);
  }

  private static PriceQuote quote(int quantity) {
    return PriceCalculator.calculate(BASE, TIERS, quantity);
  }

  @Test
  void usesTheBasePriceBelowTheFirstTier() {
    PriceQuote quote = quote(49);

    assertThat(quote.unitPrice()).isEqualTo(BASE);
    assertThat(quote.total()).isEqualTo(money("9089.50"));
    assertThat(quote.tierMinQuantity()).isNull();
    assertThat(quote.basePrice()).isEqualTo(BASE);
  }

  @Test
  void aTierStartsExactlyAtItsMinimumQuantity() {
    assertThat(quote(50).unitPrice()).isEqualTo(money("170"));
    assertThat(quote(50).tierMinQuantity()).isEqualTo(50);
    assertThat(quote(199).unitPrice()).isEqualTo(money("170"));
    assertThat(quote(200).unitPrice()).isEqualTo(money("150.25"));
    assertThat(quote(200).tierMinQuantity()).isEqualTo(200);
  }

  @Test
  void theHighestTierReachedAppliesToAllUnits() {
    PriceQuote quote = quote(60);

    assertThat(quote.unitPrice()).isEqualTo(money("170"));
    // 60 x 170, not 49 x 185.50 + 11 x 170.
    assertThat(quote.total()).isEqualTo(money("10200"));
  }

  @Test
  void aQuantityAboveEveryTierUsesTheLastOne() {
    PriceQuote quote = quote(10_000_000);

    assertThat(quote.unitPrice()).isEqualTo(money("150.25"));
    assertThat(quote.total()).isEqualTo(money("1502500000"));
  }

  @Test
  void aSingleUnitCostsTheBasePrice() {
    assertThat(quote(1).total()).isEqualTo(BASE);
  }

  @Test
  void tiersMayComeInAnyOrder() {
    List<PriceTier> shuffled = List.of(TIERS.get(1), TIERS.get(0));

    assertThat(PriceCalculator.calculate(BASE, shuffled, 100).unitPrice()).isEqualTo(money("170"));
    assertThat(PriceCalculator.calculate(BASE, shuffled, 250).unitPrice())
        .isEqualTo(money("150.25"));
  }

  @Test
  void worksWithoutAnyTiers() {
    PriceQuote quote = PriceCalculator.calculate(BASE, List.of(), 500);

    assertThat(quote.unitPrice()).isEqualTo(BASE);
    assertThat(quote.tierMinQuantity()).isNull();
  }

  @Test
  void neverChargesMoreThanTheBasePriceEvenAfterTheBasePriceDropped() {
    // The supplier lowered the base price to 160 after setting the 170 tier.
    PriceQuote quote = PriceCalculator.calculate(money("160"), TIERS, 100);

    assertThat(quote.unitPrice()).isEqualTo(money("160"));
    assertThat(quote.tierMinQuantity()).isNull();
    assertThat(PriceCalculator.calculate(money("160"), TIERS, 300).unitPrice())
        .isEqualTo(money("150.25"));
  }

  @Test
  void aTierEqualToTheBasePriceIsNotReportedAsApplied() {
    PriceQuote quote =
        PriceCalculator.calculate(money("100"), List.of(new PriceTier(10, money("100"))), 20);

    assertThat(quote.unitPrice()).isEqualTo(money("100"));
    assertThat(quote.tierMinQuantity()).isNull();
  }

  @Test
  void keepsFourDecimalPlacesForTinyPrices() {
    Money screw = money("0.0125");

    PriceQuote quote =
        PriceCalculator.calculate(screw, List.of(new PriceTier(1000, money("0.0099"))), 12_000);

    assertThat(quote.unitPrice().toPlainString()).isEqualTo("0.0099");
    assertThat(quote.total().toPlainString()).isEqualTo("118.8000");
  }

  @Test
  void rejectsQuantitiesOutOfRange() {
    for (int bad : new int[] {0, -5, PriceCalculator.MAX_QUANTITY + 1}) {
      assertThatThrownBy(() -> PriceCalculator.calculate(BASE, TIERS, bad))
          .isInstanceOf(DomainException.class)
          .hasMessageContaining("between 1 and");
    }
  }

  @Test
  void rejectsTiersInAnotherCurrency() {
    List<PriceTier> euros =
        List.of(new PriceTier(10, new Money(new BigDecimal("1"), new CurrencyCode("EUR"))));

    assertThatThrownBy(() -> PriceCalculator.calculate(BASE, euros, 20))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
