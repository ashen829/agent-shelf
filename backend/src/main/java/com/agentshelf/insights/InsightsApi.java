package com.agentshelf.insights;

import com.agentshelf.insights.internal.AgentEventStore;
import com.agentshelf.insights.internal.InsightsService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Public API of the insights module. Every read is for one supplier. */
@Component
public class InsightsApi {

  private final AgentEventStore store;
  private final InsightsService service;

  InsightsApi(AgentEventStore store, InsightsService service) {
    this.store = store;
    this.service = service;
  }

  /** The supplier's latest agent tool calls, newest first, at most {@code limit}. */
  public List<AgentEvent> recentAgentEvents(UUID supplierId, int limit) {
    return store.recent(supplierId, Math.max(1, Math.min(limit, 200)));
  }

  /**
   * What agents did with the supplier's catalog in the last {@code days} days, and how its quotes
   * went. The caller keeps {@code days} within the 90 days events are kept.
   */
  public InsightsReport report(UUID supplierId, int days) {
    return service.report(supplierId, days, Instant.now());
  }
}
