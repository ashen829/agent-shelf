package com.agentshelf.enrichment.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.enrichment.internal.domain.TokenUsage;
import com.agentshelf.enrichment.internal.model.EnrichmentProperties.Pricing;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class AiCostTest {

  /**
   * Claude Haiku 5.5 through the Batches API: $0.10 in, $0.50 out, cache read 0.1x, write 1.25x.
   */
  private static final Pricing HAIKU_BATCH =
      new Pricing(
          new BigDecimal("0.10"),
          new BigDecimal("0.50"),
          new BigDecimal("0.10"),
          new BigDecimal("1.25"),
          new BigDecimal("0.50"));

  @Test
  void addsUpEveryKindOfTokenAndHalvesItForBatches() {
    // The second real run: 20 products.
    TokenUsage usage = new TokenUsage(2_779, 3_142, 21_565, 1_135);

    // (2779*0.10 + 3142*0.50 + 21565*0.10*0.10 + 1135*0.10*1.25) / 1e6 * 0.5
    assertThat(AiCost.of(usage, HAIKU_BATCH)).isEqualByComparingTo("0.001103");
  }

  @Test
  void aJobWithoutTokensCostsNothing() {
    assertThat(AiCost.of(TokenUsage.NONE, HAIKU_BATCH)).isEqualByComparingTo("0");
  }

  @Test
  void roundsToSixPlacesAndKeepsThem() {
    BigDecimal cost = AiCost.of(new TokenUsage(1, 1, 0, 0), HAIKU_BATCH);

    assertThat(cost.scale()).isEqualTo(6);
    assertThat(cost).isEqualByComparingTo("0.000000");
    assertThat(AiCost.of(new TokenUsage(0, 3, 0, 0), HAIKU_BATCH)).isEqualByComparingTo("0.000001");
  }

  @Test
  void fiveHundredProductsLikeTheRealRunsCostWellUnderADollar() {
    // About 140 uncached input, 900 cached and 160 output tokens per product.
    TokenUsage usage = new TokenUsage(70_000, 80_000, 450_000, 1_200);

    assertThat(AiCost.of(usage, HAIKU_BATCH)).isLessThan(BigDecimal.ONE);
  }

  @Test
  void followsTheConfiguredPrices() {
    Pricing pricier =
        new Pricing(
            new BigDecimal("1"),
            new BigDecimal("5"),
            new BigDecimal("0.1"),
            new BigDecimal("1.25"),
            BigDecimal.ZERO);

    assertThat(AiCost.of(new TokenUsage(1_000_000, 1_000_000, 0, 0), pricier))
        .isEqualByComparingTo("6");
  }
}
