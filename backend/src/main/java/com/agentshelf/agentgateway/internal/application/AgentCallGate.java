package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.persistence.BuyerAgentRepository;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import java.nio.charset.StandardCharsets;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Decides whether an agent may make a call now, and notes that it did. Counts live in PostgreSQL
 * (one atomic upsert per window), never in memory, so the limit holds across backend instances.
 * Windows are fixed (a minute, a UTC day): at a boundary a key can briefly make up to twice the
 * limit, which is fine for protecting the service. A refused call counts too, so a flood keeps
 * itself refused. See ADR 0010.
 */
@Service
public class AgentCallGate {

  /** How long old counters are kept: longer than the longest window. */
  public static final Duration KEEP = Duration.ofDays(2);

  private static final String COUNT =
      """
      INSERT INTO agentgateway.agent_rate_window
          (agent_id, supplier_id, window_kind, window_start, call_count)
      VALUES (:agent, :supplier, :kind, :start, 1)
      ON CONFLICT (agent_id, window_kind, window_start)
      DO UPDATE SET call_count = agent_rate_window.call_count + 1
      RETURNING call_count
      """;

  /** The answer: allowed, or refused with the seconds until the agent may try again. */
  public record Decision(boolean allowed, long retryAfterSeconds) {}

  private final JdbcClient jdbc;
  private final BuyerAgentRepository agents;
  private final int perMinute;
  private final int perDay;
  private final int suggestionsPerMinute;
  private final int suggestionsPerDay;

  AgentCallGate(
      JdbcClient jdbc,
      BuyerAgentRepository agents,
      @Value("${agentshelf.agentgateway.limit-per-minute:60}") int perMinute,
      @Value("${agentshelf.agentgateway.limit-per-day:5000}") int perDay,
      @Value("${agentshelf.suggestions.limit-per-minute:300}") int suggestionsPerMinute,
      @Value("${agentshelf.suggestions.limit-per-day:10000}") int suggestionsPerDay) {
    if (perMinute < 1 || perDay < perMinute) {
      throw new IllegalArgumentException(
          "agentshelf.agentgateway limits need 1 <= limit-per-minute <= limit-per-day");
    }
    if (suggestionsPerMinute < 1 || suggestionsPerDay < suggestionsPerMinute) {
      throw new IllegalArgumentException(
          "agentshelf.suggestions limits need 1 <= limit-per-minute <= limit-per-day");
    }
    this.suggestionsPerMinute = suggestionsPerMinute;
    this.suggestionsPerDay = suggestionsPerDay;
    this.jdbc = jdbc;
    this.agents = agents;
    this.perMinute = perMinute;
    this.perDay = perDay;
  }

  /** Counts one call by this agent at {@code now} and says whether it is within its limits. */
  @Transactional
  public Decision admit(AgentPrincipal agent, Instant now) {
    Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
    Instant day = now.truncatedTo(ChronoUnit.DAYS);
    UUID supplier = agent instanceof AgentPrincipal.SupplierKey key ? key.supplierId() : null;
    long inMinute = count(agent.limitedAs(), supplier, "MINUTE", minute);
    long inDay = count(agent.limitedAs(), supplier, "DAY", day);
    if (agent instanceof AgentPrincipal.SupplierKey key) {
      agents.touchLastUsed(key.agentId(), now, now.minus(Duration.ofMinutes(1)));
    }

    return decide(inMinute, perMinute, inDay, perDay, now);
  }

  /**
   * Counts one call from this network in the storefront, where nobody has an account (ADR 0035).
   *
   * @param network a hash, never the address
   */
  @Transactional
  public Decision admitNetwork(String network, int perMinute, int perDay, Instant now) {
    return admitCounted("shop:" + network, perMinute, perDay, now);
  }

  /**
   * Counts one request for suggestions. People type many letters, so these have a counter of their
   * own and use up nothing else.
   *
   * @param who a hash of a network or the ID of a buyer, never an address
   */
  @Transactional
  public Decision admitSuggestion(String who, Instant now) {
    return admitCounted("suggest:" + who, suggestionsPerMinute, suggestionsPerDay, now);
  }

  private Decision admitCounted(String counter, int perMinute, int perDay, Instant now) {
    UUID name = UUID.nameUUIDFromBytes(counter.getBytes(StandardCharsets.UTF_8));
    Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
    Instant day = now.truncatedTo(ChronoUnit.DAYS);
    return decide(
        count(name, null, "MINUTE", minute), perMinute, count(name, null, "DAY", day), perDay, now);
  }

  private static Decision decide(
      long inMinute, int perMinute, long inDay, int perDay, Instant now) {
    long wait = 0;
    if (inMinute > perMinute) {
      Instant end = now.truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(1));
      wait = secondsUntil(now, end);
    }
    if (inDay > perDay) {
      Instant end = now.truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(1));
      wait = Math.max(wait, secondsUntil(now, end));
    }
    return new Decision(wait == 0, wait);
  }

  /** Deletes counters of windows that are over for good. */
  @Transactional
  public int purge(Instant now) {
    return jdbc.sql("DELETE FROM agentgateway.agent_rate_window WHERE window_start < :before")
        .param("before", at(now.minus(KEEP)))
        .update();
  }

  private long count(UUID agent, @Nullable UUID supplier, String kind, Instant start) {
    Long count =
        jdbc.sql(COUNT)
            .param("agent", agent)
            .param("supplier", supplier, Types.OTHER)
            .param("kind", kind)
            .param("start", at(start))
            .query(Long.class)
            .single();
    return count;
  }

  private static long secondsUntil(Instant now, Instant end) {
    return Math.max(1, (Duration.between(now, end).toMillis() + 999) / 1000);
  }

  private static OffsetDateTime at(Instant instant) {
    return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
  }
}
