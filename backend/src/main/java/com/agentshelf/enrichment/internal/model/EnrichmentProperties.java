package com.agentshelf.enrichment.internal.model;

import java.math.BigDecimal;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * AI cleanup settings ({@code agentshelf.enrichment.*}). Off by default; turning it on needs the
 * Claude key in {@code AGENTSHELF_CLAUDE_KEY}.
 *
 * @param enabled switch for AI cleanup: on wherever a Claude key is set and the cost is wanted
 * @param claudeKey the Claude API key; never logged
 * @param model the Claude model for cleanup (CLAUDE.md: Haiku, through the Batches API)
 * @param baseUrl only for tests against a fake API; empty means the real API
 * @param maxProducts most products sent in one job
 * @param firstCheck how long after sending a batch to look at it for the first time
 * @param checkEvery how often to look at a batch that is still running
 * @param pricing what the model costs, to work out each job's cost from its token counts
 */
@ConfigurationProperties("agentshelf.enrichment")
public record EnrichmentProperties(
    @DefaultValue("false") boolean enabled,
    @Nullable String claudeKey,
    @DefaultValue("claude-haiku-5-5") String model,
    @Nullable String baseUrl,
    @DefaultValue("5000") int maxProducts,
    @DefaultValue("30s") Duration firstCheck,
    @DefaultValue("1m") Duration checkEvery,
    @DefaultValue Pricing pricing) {

  /**
   * Dollars per million tokens, for the configured model (the defaults are Claude Haiku 5.5 through
   * the Batches API). Cached reads and writes are multiples of the input price.
   */
  public record Pricing(
      @DefaultValue("0.10") BigDecimal inputPerMillion,
      @DefaultValue("0.50") BigDecimal outputPerMillion,
      @DefaultValue("0.10") BigDecimal cacheReadMultiplier,
      @DefaultValue("1.25") BigDecimal cacheWriteMultiplier,
      @DefaultValue("0.50") BigDecimal batchDiscount) {}

  @Override
  public String toString() {
    // Keeps the key out of logs and error messages.
    return "EnrichmentProperties[enabled=%s, model=%s, maxProducts=%d]"
        .formatted(enabled, model, maxProducts);
  }
}
