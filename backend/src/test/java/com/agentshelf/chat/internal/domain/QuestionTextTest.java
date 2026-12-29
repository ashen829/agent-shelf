package com.agentshelf.chat.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QuestionTextTest {

  @Test
  void tidiesWhatWasTyped() {
    assertThat(new QuestionText("  rice\u0000\tfor\r\n100 \u001b[31m ").value())
        .isEqualTo("rice  for\n100  [31m");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "  \n ", "\u0000"})
  void refusesNothing(String text) {
    assertThatThrownBy(() -> new QuestionText(text)).isInstanceOf(DomainException.class);
  }

  @Test
  void refusesMoreThanTheLimit() {
    assertThat(new QuestionText("a".repeat(QuestionText.MAX)).value()).hasSize(QuestionText.MAX);
    assertThatThrownBy(() -> new QuestionText("a".repeat(QuestionText.MAX + 1)))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("1000");
  }

  @Test
  void theTitleIsTheFirstWords() {
    assertThat(new QuestionText("Rice\nin bags").title()).isEqualTo("Rice in bags");
    assertThat(new QuestionText("word ".repeat(40)).title())
        .isEqualTo("word ".repeat(12).strip() + "…");
    assertThat(new QuestionText("x".repeat(200)).title()).isEqualTo("x".repeat(60) + "…");
    // Never cuts an emoji in half.
    assertThat(new QuestionText("x".repeat(59) + "😀" + "y".repeat(50)).title())
        .isEqualTo("x".repeat(59) + "…");
  }

  @Test
  void otherScriptsTakeMoreTokens() {
    assertThat(TextSize.tokens("")).isZero();
    assertThat(TextSize.tokens("red rice")).isEqualTo(3);
    assertThat(TextSize.tokens("රතු")).isEqualTo(6);
  }

  @Test
  void costsWhatTheTokensCost() {
    AnswerCost prices =
        new AnswerCost(
            new BigDecimal("0.10"),
            new BigDecimal("0.50"),
            new BigDecimal("0.10"),
            new BigDecimal("1.25"));

    assertThat(prices.of(new TokenUsage(1_000_000, 1_000_000, 1_000_000, 1_000_000)))
        .isEqualByComparingTo("0.735");
    assertThat(prices.of(TokenUsage.NONE)).isEqualByComparingTo("0");
  }
}
