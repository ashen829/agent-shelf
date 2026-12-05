package com.agentshelf.rules.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.rules.RuleSet;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class SettingsRulesTest {

  private static RuleSet rules(
      @Nullable String minimum, @Nullable String discount, int days, List<String> areas) {
    return new RuleSet(
        minimum == null ? null : new Money(new BigDecimal(minimum), new CurrencyCode("LKR")),
        discount == null ? null : new BigDecimal(discount),
        days,
        areas);
  }

  private static void rejects(String message, RuleSet rules) {
    assertThatThrownBy(() -> SettingsRules.validate(rules))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining(message);
  }

  @Test
  void acceptsTheDefaultsAndSensibleRules() {
    assertThat(SettingsRules.validate(RuleSet.defaults())).isEqualTo(RuleSet.defaults());

    RuleSet valid = SettingsRules.validate(rules("5000", "20.50", 30, List.of("Colombo")));

    assertThat(Objects.requireNonNull(valid.minimumOrder()).toPlainString()).isEqualTo("5000.0000");
    assertThat(valid.maxDiscountPercent()).isEqualByComparingTo("20.5");
    assertThat(valid.quoteExpiryDays()).isEqualTo(30);
  }

  @Test
  void theMinimumOrderMustBeAboveZero() {
    rejects("minimum order value must be above 0", rules("0", null, 7, List.of()));
  }

  @Test
  void theMaximumDiscountIsMoreThanZeroAndAtMostNinetyPercent() {
    rejects("maximum discount", rules(null, "0", 7, List.of()));
    rejects("maximum discount", rules(null, "90.01", 7, List.of()));
    rejects("maximum discount", rules(null, "12.345", 7, List.of()));
    assertThat(SettingsRules.validate(rules(null, "90", 7, List.of())).maxDiscountPercent())
        .isEqualByComparingTo("90");
  }

  @Test
  void quotesStayValidForOneToNinetyDays() {
    rejects("1 to 90 days", rules(null, null, 0, List.of()));
    rejects("1 to 90 days", rules(null, null, 91, List.of()));
    assertThat(SettingsRules.validate(rules(null, null, 1, List.of())).quoteExpiryDays()).isOne();
  }

  @Test
  void tidiesAreaNamesAndRefusesTheSameAreaTwice() {
    RuleSet tidy =
        SettingsRules.validate(rules(null, null, 7, List.of("  Kandy   City ", "Galle")));

    assertThat(tidy.deliveryAreas()).containsExactly("Kandy City", "Galle");
    rejects(
        "is in the delivery areas twice", rules(null, null, 7, List.of("Colombo", " colombo ")));
  }

  @Test
  void areaNamesNeedOneToSixtyCharactersWithoutControlCharacters() {
    rejects("1 to 60 characters", rules(null, null, 7, List.of("   ")));
    rejects("1 to 60 characters", rules(null, null, 7, List.of("x".repeat(61))));
    rejects("1 to 60 characters", rules(null, null, 7, List.of("Col\u0000ombo")));
  }

  @Test
  void acceptsAtMostTwoHundredAreas() {
    List<String> areas = new ArrayList<>();
    for (int i = 0; i < 201; i++) {
      areas.add("Area " + i);
    }
    rejects("At most 200 delivery areas", rules(null, null, 7, areas));
    assertThat(SettingsRules.validate(rules(null, null, 7, areas.subList(0, 200))).deliveryAreas())
        .hasSize(200);
  }
}
