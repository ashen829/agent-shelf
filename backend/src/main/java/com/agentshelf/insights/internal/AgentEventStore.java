package com.agentshelf.insights.internal;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.insights.AgentEvent;
import com.agentshelf.shared.Ids;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Insert-only storage of agent tool calls. Every read is scoped by supplier. */
@Repository
public class AgentEventStore {

  private final JdbcClient jdbc;

  AgentEventStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public void save(AgentToolCalled call) {
    jdbc.sql(
            """
            INSERT INTO insights.agent_event
                (id, supplier_id, buyer_agent_id, tool, query, category, result_count, outcome,
                 duration_ms, created_at)
            VALUES (:id, :supplier, :agent, :tool, :query, :category, :count, :outcome,
                    :duration, :at)
            """)
        .param("id", Ids.newId())
        .param("supplier", call.supplierId())
        .param("agent", call.agentId())
        .param("tool", call.tool())
        .param("query", call.query())
        .param("category", call.category())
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
            SELECT id, buyer_agent_id, tool, query, category, result_count, outcome, duration_ms,
                   created_at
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
                rs.getString("tool"),
                rs.getString("query"),
                rs.getString("category"),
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

  private static OffsetDateTime utc(Instant instant) {
    return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
  }
}
