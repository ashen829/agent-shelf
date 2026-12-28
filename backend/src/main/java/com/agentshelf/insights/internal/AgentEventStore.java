package com.agentshelf.insights.internal;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.insights.AgentEvent;
import com.agentshelf.insights.InsightsReport;
import com.agentshelf.shared.Ids;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Insert-only storage of agent tool calls. Every read is scoped by supplier. */
@Repository
public class AgentEventStore {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final TypeReference<Map<String, String>> FILTERS = new TypeReference<>() {};

  private final JdbcClient jdbc;

  AgentEventStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void save(AgentToolCalled call) {
    jdbc.sql(
            """
            INSERT INTO insights.agent_event
                (id, supplier_id, buyer_agent_id, agent_name, tool, query, category, filters,
                 near_place, result_count, outcome, duration_ms, created_at)
            VALUES (:id, :supplier, :agent, :agentName, :tool, :query, :category,
                    cast(:filters AS jsonb), :nearPlace, :count, :outcome, :duration, :at)
            """)
        .param("id", Ids.newId())
        .param("supplier", call.supplierId())
        .param("agent", call.agentId())
        .param("agentName", call.agentName())
        .param("tool", call.tool())
        .param("query", call.query())
        .param("category", call.category())
        .param("filters", JSON.writeValueAsString(call.filters()))
        .param("nearPlace", call.nearPlace())
        .param("count", call.resultCount())
        .param("outcome", call.outcome().name())
        .param("duration", call.durationMs())
        .param("at", utc(call.at()))
        .update();
  }

  /** Index agent_event_supplier_created_ix. */
  public List<AgentEvent> recent(UUID supplierId, int limit) {
    return jdbc.sql(
            """
            SELECT id, buyer_agent_id, agent_name, tool, query, category, filters,
                   near_place, result_count, outcome, duration_ms, created_at
            FROM insights.agent_event
            WHERE supplier_id = :supplier
            ORDER BY created_at DESC, id DESC
            LIMIT :limit
            """)
        .param("supplier", supplierId)
        .param("limit", limit)
        .query((rs, row) ->
            new AgentEvent(
                rs.getObject("id", UUID.class),
                rs.getObject("buyer_agent_id", UUID.class),
                rs.getString("agent_name"),
                rs.getString("tool"),
                rs.getString("query"),
                rs.getString("category"),
                filters(rs),
                rs.getBoolean("near_place"),
                rs.getObject("result_count", Integer.class),
                AgentToolCalled.Outcome.valueOf(rs.getString("outcome")),
                rs.getLong("duration_ms"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  /** Deletes events created before {@code before}. Index agent_event_created_ix. */
  public int deleteBefore(Instant before) {
    return jdbc.sql("DELETE FROM insights.agent_event WHERE created_at < :before")
        .param("before", utc(before))
        .update();
  }

  private static InsightsReport.SearchTerms terms(ResultSet rs) throws SQLException {
    return new InsightsReport.SearchTerms(
        rs.getString("query"), rs.getString("category"), filters(rs), rs.getBoolean("near_place"));
  }

  private static Map<String, String> filters(ResultSet rs) throws SQLException {
    return JSON.readValue(rs.getString("filters"), FILTERS);
  }

  private static OffsetDateTime utc(Instant instant) {
    return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
  }

  /**
   * Searches that found something, grouped by words, category, filters and place, ignoring case and
   * spaces. Index agent_event_search_ix.
   */
  public List<InsightsReport.SearchStat> topSearches(UUID supplierId, Instant since, int limit) {
    return jdbc.sql(
            """
            SELECT (array_agg(query ORDER BY created_at DESC))[1] AS query,
                   (array_agg(category ORDER BY created_at DESC))[1] AS category,
                   filters, near_place,
                   count(*) AS times,
                   avg(result_count) AS average_results,
                   max(created_at) AS last_at
            FROM insights.agent_event
            WHERE supplier_id = :supplier AND created_at >= :since AND tool = 'search_products'
              AND outcome = 'OK' AND result_count > 0
            GROUP BY lower(regexp_replace(btrim(query), '[[:space:]]+', ' ', 'g')),
                     lower(category), filters, near_place
            ORDER BY times DESC, last_at DESC
            LIMIT :limit
            """)
        .param("supplier", supplierId)
        .param("since", utc(since))
        .param("limit", limit)
        .query((rs, row) ->
            new InsightsReport.SearchStat(
                terms(rs),
                rs.getLong("times"),
                rs.getDouble("average_results"),
                rs.getObject("last_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  /**
   * Searches that found nothing, grouped like {@link #topSearches}. Index agent_event_search_ix.
   */
  public List<InsightsReport.MissedSearch> missedSearches(
      UUID supplierId, Instant since, int limit) {
    return jdbc.sql(
            """
            SELECT (array_agg(query ORDER BY created_at DESC))[1] AS query,
                   (array_agg(category ORDER BY created_at DESC))[1] AS category,
                   filters, near_place,
                   count(*) AS times,
                   max(created_at) AS last_at
            FROM insights.agent_event
            WHERE supplier_id = :supplier AND created_at >= :since AND tool = 'search_products'
              AND outcome = 'OK' AND result_count = 0
            GROUP BY lower(regexp_replace(btrim(query), '[[:space:]]+', ' ', 'g')),
                     lower(category), filters, near_place
            ORDER BY times DESC, last_at DESC
            LIMIT :limit
            """)
        .param("supplier", supplierId)
        .param("since", utc(since))
        .param("limit", limit)
        .query((rs, row) ->
            new InsightsReport.MissedSearch(
                terms(rs),
                rs.getLong("times"),
                rs.getObject("last_at", OffsetDateTime.class).toInstant()))
        .list();
  }

  /** What one agent did in a period. */
  public record AgentCalls(
      UUID agentId, String agentName, long calls, long searches, long refusedCalls) {}

  /** Calls per agent. Index agent_event_supplier_created_ix. */
  public List<AgentCalls> callsPerAgent(UUID supplierId, Instant since) {
    return jdbc.sql(
            """
            SELECT buyer_agent_id,
                   (array_agg(agent_name ORDER BY created_at DESC))[1] AS agent_name,
                   count(*) AS calls,
                   count(*) FILTER (WHERE tool = 'search_products') AS searches,
                   count(*) FILTER (WHERE outcome <> 'OK') AS refused
            FROM insights.agent_event
            WHERE supplier_id = :supplier AND created_at >= :since
            GROUP BY buyer_agent_id
            """)
        .param("supplier", supplierId)
        .param("since", utc(since))
        .query((rs, row) ->
            new AgentCalls(
                rs.getObject("buyer_agent_id", UUID.class),
                rs.getString("agent_name"),
                rs.getLong("calls"),
                rs.getLong("searches"),
                rs.getLong("refused")))
        .list();
  }

  /** How many searches there were, and how many found nothing. Index agent_event_search_ix. */
  public long[] searchCounts(UUID supplierId, Instant since) {
    return jdbc.sql(
            """
            SELECT count(*) AS searches,
                   count(*) FILTER (WHERE result_count = 0) AS misses
            FROM insights.agent_event
            WHERE supplier_id = :supplier AND created_at >= :since AND tool = 'search_products'
              AND outcome = 'OK'
            """)
        .param("supplier", supplierId)
        .param("since", utc(since))
        .query((rs, row) -> new long[] {rs.getLong("searches"), rs.getLong("misses")})
        .single();
  }
}
