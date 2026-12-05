package com.agentshelf.rules.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceTier;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TierRulesTest {

  private static final CurrencyCode LKR = new CurrencyCode("LKR");
  private static final Money BASE = money("185.5");

  private static Money money(String amount) {
    return new Money(new BigDecimal(amount), LKR);
  }

  private static PriceTier tier(int from, String price) {
    return new PriceTier(from, money(price));
  }

  private static void rejects(String message, PriceTier... tiers) {
    assertThatThrownBy(() -> TierRules.validate(BASE, List.of(tiers)))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining(message);
  }

  @Test
  void acceptsNoTiersAndSortsTheOnesItGets() {
    assertThat(TierRules.validate(BASE, List.of())).isEmpty();

    List<PriceTier> sorted =
        TierRules.validate(BASE, List.of(tier(200, "150"), tier(50, "170"), tier(20, "180")));

    assertThat(sorted).extracting(PriceTier::minQuantity).containsExactly(20, 50, 200);
  }

  @Test
  void acceptsAtMostTenTiers() {
    List<PriceTier> ten = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      ten.add(tier(10 + i, String.valueOf(100 - i)));
    }
    assertThat(TierRules.validate(BASE, ten)).hasSize(10);

    ten.add(tier(100, "1"));
    assertThatThrownBy(() -> TierRules.validate(BASE, ten))
        .hasMessageContaining("At most 10 quantity prices");
  }

  @Test
  void tiersStartAtTwoOrMore() {
    rejects("start at 2 or more", tier(1, "100"));
    rejects("start at 2 or more", tier(0, "100"));
    rejects("start at 2 or more", tier(PriceCalculator.MAX_QUANTITY + 1, "100"));
    assertThat(TierRules.validate(BASE, List.of(tier(2, "100")))).hasSize(1);
  }

  @Test
  void quantitiesMustDiffer() {
    rejects("Two quantity prices start at 50 units", tier(50, "170"), tier(50, "160"));
  }

  @Test
  void pricesMustBeAboveZero() {
    rejects("for 50 or more must be above 0", tier(50, "0"));
  }

  @Test
  void aTierMustBeCheaperThanTheBasePrice() {
    rejects(
        "The price for 50 or more (LKR 185.5) must be lower than the base price (LKR 185.5)",
        tier(50, "185.5"));
    rejects("must be lower than the base price", tier(50, "200"));
  }

  @Test
  void aTierMustBeCheaperThanTheOneBelowIt() {
    rejects(
        "The price for 200 or more (LKR 170) must be lower than the price for 50 or more (LKR 170)",
        tier(50, "170"),
        tier(200, "170"));
    rejects("must be lower than the price for 50 or more", tier(50, "150"), tier(200, "160"));
  }

  @Test
  void aTierMayNotGoDeeperThanTheMaximumDiscount() {
    // Base 185.5, at most 20% off: the lowest allowed price is 148.40.
    assertThatThrownBy(
            () -> TierRules.validate(BASE, List.of(tier(50, "148.39")), new BigDecimal("20")))
        .isInstanceOf(DomainException.class)
        .hasMessage(
            "The price for 50 or more (LKR 148.39) goes deeper than your maximum discount of 20%."
                + " The lowest allowed is LKR 148.4.");
    assertThat(TierRules.validate(BASE, List.of(tier(50, "148.40")), new BigDecimal("20")))
        .hasSize(1);
    assertThat(TierRules.validate(BASE, List.of(tier(50, "1")), null)).hasSize(1);
  }

  @Test
  void aTierMustUseTheProductsCurrency() {
    PriceTier euros = new PriceTier(10, new Money(new BigDecimal("1"), new CurrencyCode("EUR")));

    assertThatThrownBy(() -> TierRules.validate(BASE, List.of(euros)))
        .hasMessageContaining("in LKR");
  }

  @Test
  void showsPricesWithoutTrailingZeros() {
    assertThatThrownBy(() -> TierRules.validate(money("100.0000"), List.of(tier(5, "100.5000"))))
        .hasMessageContaining("(LKR 100.5)")
        .hasMessageContaining("(LKR 100)");
  }
}
