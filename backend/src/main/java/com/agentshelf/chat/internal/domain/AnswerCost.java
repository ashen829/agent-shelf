package com.agentshelf.chat.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Works out what tokens cost, in dollars with six places: an answer costs fractions of a cent, so
 * this is not {@code Money}. Prices are per million tokens; cached reads and writes are multiples
 * of the input price.
 */
public record AnswerCost(
    BigDecimal input, BigDecimal output, BigDecimal cacheRead, BigDecimal cacheWrite) {

  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  public BigDecimal of(TokenUsage usage) {
    return times(usage.input(), input)
        .add(times(usage.output(), output))
        .add(times(usage.cacheRead(), input.multiply(cacheRead)))
        .add(times(usage.cacheWrite(), input.multiply(cacheWrite)))
        .divide(MILLION, 6, RoundingMode.HALF_UP);
  }

  private static BigDecimal times(long tokens, BigDecimal price) {
    return BigDecimal.valueOf(tokens).multiply(price);
  }
}
