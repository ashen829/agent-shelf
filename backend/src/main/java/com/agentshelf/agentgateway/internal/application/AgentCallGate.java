package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.persistence.BuyerAgentRepository;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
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

  AgentCallGate(
      JdbcClient jdbc,
      BuyerAgentRepository agents,
      @Value("${agentshelf.agentgateway.limit-per-minute:60}") int perMinute,
      @Value("${agentshelf.agentgateway.limit-per-day:5000}") int perDay) {
    if (perMinute < 1 || perDay < perMinute) {
      throw new IllegalArgumentException(
          "agentshelf.agentgateway limits need 1 <= limit-per-minute <= limit-per-day");
    }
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
    long inMinute = count(agent, "MINUTE", minute);
    long inDay = count(agent, "DAY", day);
    if (agent instanceof AgentPrincipal.SupplierKey key) {
      agents.touchLastUsed(key.agentId(), now, now.minus(Duration.ofMinutes(1)));
    }

    long wait = 0;
    if (inMinute > perMinute) {
      wait = Math.max(wait, secondsUntil(now, minute.plus(Duration.ofMinutes(1))));
    }
    if (inDay > perDay) {
      wait = Math.max(wait, secondsUntil(now, day.plus(Duration.ofDays(1))));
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

  private long count(AgentPrincipal agent, String kind, Instant start) {
    Long count =
        jdbc.sql(COUNT)
            .param("agent", agent.limitedAs())
            .param(
                "supplier",
                agent instanceof AgentPrincipal.SupplierKey key ? key.supplierId() : null,
                Types.OTHER)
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
