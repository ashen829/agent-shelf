package com.agentshelf.enrichment.internal.application;

import com.agentshelf.enrichment.internal.domain.TokenUsage;
import com.agentshelf.enrichment.internal.model.EnrichmentProperties.Pricing;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What a job cost, worked out from its token counts and the configured prices. Dollars with six
 * places: a job costs fractions of a cent, so this is not {@code Money} (four places, for prices).
 */
public final class AiCost {

  public static final String CURRENCY = "USD";
  public static final int SCALE = 6;
  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  private AiCost() {}

  public static BigDecimal of(TokenUsage usage, Pricing pricing) {
    BigDecimal input = pricing.inputPerMillion();
    BigDecimal total =
        BigDecimal.valueOf(usage.inputTokens())
            .multiply(input)
            .add(BigDecimal.valueOf(usage.outputTokens()).multiply(pricing.outputPerMillion()))
            .add(
                BigDecimal.valueOf(usage.cacheReadTokens())
                    .multiply(input)
                    .multiply(pricing.cacheReadMultiplier()))
            .add(
                BigDecimal.valueOf(usage.cacheWriteTokens())
                    .multiply(input)
                    .multiply(pricing.cacheWriteMultiplier()));
    return total
        .multiply(BigDecimal.ONE.subtract(pricing.batchDiscount()))
        .divide(MILLION, SCALE, RoundingMode.HALF_UP);
  }
}
