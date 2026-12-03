package com.agentshelf.enrichment.internal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.enrichment.internal.model.EnrichmentProperties.Pricing;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class EnrichmentModelConfigTest {

  private static final Pricing PRICING =
      new Pricing(
          new BigDecimal("0.10"),
          new BigDecimal("0.50"),
          new BigDecimal("0.10"),
          new BigDecimal("1.25"),
          new BigDecimal("0.50"));

  @Test
  void refusesToStartWithoutAKey() {
    EnrichmentProperties noKey =
        new EnrichmentProperties(
            true,
            " ",
            "claude-haiku-5-5",
            null,
            10,
            Duration.ofSeconds(30),
            Duration.ofMinutes(1),
            PRICING);

    assertThatThrownBy(() ->
            new EnrichmentModelConfig().claudeEnrichmentModel(noKey, JsonMapper.builder().build()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("AGENTSHELF_CLAUDE_KEY");
  }

  @Test
  void neverPrintsTheKey() {
    EnrichmentProperties properties =
        new EnrichmentProperties(
            true,
            "sk-secret-value",
            "claude-haiku-5-5",
            null,
            10,
            Duration.ofSeconds(30),
            Duration.ofMinutes(1),
            PRICING);

    assertThat(properties.toString()).doesNotContain("sk-secret-value");
  }
}
