package com.agentshelf.chat.internal.model;

import java.math.BigDecimal;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the chat ({@code agentshelf.chat.*}, ADR 0034). Off by default; turning it on needs
 * the marketplace and the Claude key in {@code AGENTSHELF_CLAUDE_KEY}.
 *
 * @param claudeKey the Claude API key; never logged
 * @param baseUrl only for tests against a fake API; empty means the real API
 * @param monthlyBudgetUsd the chat pauses when a month's answers cost this much
 * @param buyerQuestionsPerDay questions one buyer may ask in a UTC day
 * @param buyersDailyBudgetUsd the chat pauses for buyers when their day cost this much
 * @param visitorsEnabled people without an account may chat too, with the limits below
 * @param visitorQuestionsPerDay questions one browser without an account may ask in a UTC day
 * @param networkQuestionsPerDay questions all visitors of one network address may ask in a UTC day
 * @param visitorsDailyBudgetUsd the chat pauses for visitors when their day cost this much; in a
 *     month they can use half of the budget
 * @param questionsPerChat then a new chat is needed: the whole chat is sent again each time
 * @param answerTime longest time for one answer
 * @param answersAtOnce answers one instance writes at the same time
 * @param answersPerPerson of those, for one buyer or visitor
 * @param answersPerNetwork of those, for all visitors of one network address
 */
@ConfigurationProperties("agentshelf.chat")
public record ChatProperties(
    @DefaultValue("false") boolean enabled,
    @Nullable String claudeKey,
    @DefaultValue("claude-haiku-5-5") String model,
    @Nullable String baseUrl,
    @DefaultValue("20") BigDecimal monthlyBudgetUsd,
    @DefaultValue("50") int buyerQuestionsPerDay,
    @DefaultValue("2") BigDecimal buyersDailyBudgetUsd,
    @DefaultValue("false") boolean visitorsEnabled,
    @DefaultValue("5") int visitorQuestionsPerDay,
    @DefaultValue("20") int networkQuestionsPerDay,
    @DefaultValue("1") BigDecimal visitorsDailyBudgetUsd,
    @DefaultValue("20") int questionsPerChat,
    @DefaultValue("60s") Duration answerTime,
    @DefaultValue("40") int answersAtOnce,
    @DefaultValue("3") int answersPerPerson,
    @DefaultValue("5") int answersPerNetwork,
    @DefaultValue Pricing pricing) {

  public ChatProperties {
    if (monthlyBudgetUsd.signum() < 0
        || buyersDailyBudgetUsd.signum() < 0
        || visitorsDailyBudgetUsd.signum() < 0
        || buyerQuestionsPerDay < 1
        || visitorQuestionsPerDay < 1
        || networkQuestionsPerDay < 1
        || questionsPerChat < 1
        || answersAtOnce < 1
        || answersPerPerson < 1
        || answersPerNetwork < 1
        || !answerTime.isPositive()) {
      throw new IllegalArgumentException("agentshelf.chat limits must be positive.");
    }
  }

  /** Visitors can never use up the month for buyers. */
  public BigDecimal visitorsMonthlyBudgetUsd() {
    return monthlyBudgetUsd.divide(BigDecimal.TWO);
  }

  /**
   * Dollars per million tokens for the configured model (the defaults are Claude Haiku 5.5). Cached
   * reads and writes are multiples of the input price.
   */
  public record Pricing(
      @DefaultValue("0.10") BigDecimal inputPerMillion,
      @DefaultValue("0.50") BigDecimal outputPerMillion,
      @DefaultValue("0.10") BigDecimal cacheReadMultiplier,
      @DefaultValue("1.25") BigDecimal cacheWriteMultiplier) {}

  @Override
  public String toString() {
    // Keeps the key out of logs and error messages.
    return "ChatProperties[enabled=%s, model=%s, monthlyBudgetUsd=%s]"
        .formatted(enabled, model, monthlyBudgetUsd);
  }
}
