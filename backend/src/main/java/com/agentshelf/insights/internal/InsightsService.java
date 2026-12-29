package com.agentshelf.insights.internal;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.insights.InsightsReport;
import com.agentshelf.insights.InsightsReport.AgentStat;
import com.agentshelf.insights.InsightsReport.Totals;
import com.agentshelf.quotes.AgentQuoteStats;
import com.agentshelf.quotes.QuotesApi;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Builds the insights report of one supplier from stored agent calls and its quotes. */
@Service
public class InsightsService {

  static final int TABLE_ROWS = 20;
  static final int MAX_AGENTS = 50;

  private final AgentEventStore events;
  private final QuotesApi quotes;

  InsightsService(AgentEventStore events, QuotesApi quotes) {
    this.events = events;
    this.quotes = quotes;
  }

  /** The report for the last {@code days} days, ending {@code now}. */
  @Transactional(readOnly = true)
  public InsightsReport report(UUID supplierId, int days, Instant now) {
    Instant since = now.minus(Duration.ofDays(days));
    long[] searchCounts = events.searchCounts(supplierId, since);
    List<AgentStat> all = agents(supplierId, since);

    long calls = 0;
    long quoteCount = 0;
    long approved = 0;
    long rejected = 0;
    long declined = 0;
    long expired = 0;
    long pending = 0;
    for (AgentStat agent : all) {
      calls += agent.calls();
      quoteCount += agent.quotes();
      approved += agent.approved();
      rejected += agent.rejected();
      declined += agent.declined();
      expired += agent.expired();
      pending += agent.pending();
    }
    return new InsightsReport(
        days,
        since,
        new Totals(
            calls,
            searchCounts[0],
            searchCounts[1],
            quoteCount,
            approved,
            rejected,
            declined,
            expired,
            pending,
            ApprovalRate.percent(approved, rejected, expired)),
        events.topSearches(supplierId, since, TABLE_ROWS),
        events.missedSearches(supplierId, since, TABLE_ROWS),
        all.stream().limit(MAX_AGENTS).toList());
  }

  /** Every agent that called a tool or asked for a quote in the period, busiest first. */
  private List<AgentStat> agents(UUID supplierId, Instant since) {
    Map<UUID, AgentEventStore.AgentCalls> calls = new HashMap<>();
    events.callsPerAgent(supplierId, since).forEach(c -> calls.put(c.agentId(), c));
    Map<UUID, AgentQuoteStats> quoteStats = new HashMap<>();
    quotes
        .statsPerAgent(supplierId, since)
        .forEach(q ->
            quoteStats.put(
                Objects.requireNonNullElse(q.agentId(), AgentToolCalled.MARKETPLACE), q));

    Set<UUID> ids = new HashSet<>(calls.keySet());
    ids.addAll(quoteStats.keySet());
    List<AgentStat> agents = new ArrayList<>();
    for (UUID id : ids) {
      AgentEventStore.AgentCalls c = calls.get(id);
      AgentQuoteStats q = quoteStats.get(id);
      String name =
          id.equals(AgentToolCalled.MARKETPLACE)
              ? "Marketplace buyers"
              : c != null ? c.agentName() : q != null ? q.agentName() : "Unknown agent";
      long approved = q == null ? 0 : q.approved();
      long rejected = q == null ? 0 : q.rejected();
      long declined = q == null ? 0 : q.declined();
      long expired = q == null ? 0 : q.expired();
      agents.add(
          new AgentStat(
              id,
              name,
              c == null ? 0 : c.calls(),
              c == null ? 0 : c.searches(),
              c == null ? 0 : c.refusedCalls(),
              q == null ? 0 : q.total(),
              approved,
              rejected,
              declined,
              expired,
              q == null ? 0 : q.pending(),
              ApprovalRate.percent(approved, rejected, expired)));
    }
    agents.sort(
        Comparator.comparingLong(AgentStat::calls)
            .reversed()
            .thenComparing(Comparator.comparingLong(AgentStat::quotes).reversed())
            .thenComparing(AgentStat::agentName));
    return agents;
  }
}
