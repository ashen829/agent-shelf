package com.agentshelf.insights;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What AI buying agents did with one supplier's catalog in a period. The search text comes from
 * agents: untrusted, to be shown as plain text only.
 *
 * @param days the length of the period, ending now
 * @param since the start of the period
 * @param topSearches the most frequent searches that found something, most frequent first
 * @param missedSearches the searches that found nothing: what buyers want and the supplier lacks
 * @param agents each agent that called a tool or asked for a quote, busiest first
 */
public record InsightsReport(
    int days,
    Instant since,
    Totals totals,
    List<SearchStat> topSearches,
    List<MissedSearch> missedSearches,
    List<AgentStat> agents) {

  /**
   * Counts for the whole period. {@code approvalPercent} is approved divided by approved, rejected
   * and expired quotes, rounded; null while none has ended. Pending quotes are not counted yet.
   */
  public record Totals(
      long calls,
      long searches,
      long searchesWithoutResults,
      long quotes,
      long approved,
      long rejected,
      long declined,
      long expired,
      long pending,
      @Nullable Integer approvalPercent) {}

  /**
   * What agents asked for, in their latest spelling. {@code query} and {@code category} are null
   * when not given; {@code filters} are field keys with the value in words.
   */
  public record SearchTerms(
      @Nullable String query,
      @Nullable String category,
      Map<String, String> filters,
      boolean nearPlace) {}

  /** One search, grouped ignoring case and extra spaces. */
  public record SearchStat(SearchTerms terms, long times, double averageResults, Instant lastAt) {}

  /** A search that found nothing. */
  public record MissedSearch(SearchTerms terms, long times, Instant lastAt) {}

  /** One agent's activity. {@code approvalPercent} as in {@link Totals}. */
  public record AgentStat(
      UUID agentId,
      String agentName,
      long calls,
      long searches,
      long refusedCalls,
      long quotes,
      long approved,
      long rejected,
      long declined,
      long expired,
      long pending,
      @Nullable Integer approvalPercent) {}
}
