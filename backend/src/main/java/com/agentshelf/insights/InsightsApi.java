package com.agentshelf.insights;

import com.agentshelf.insights.internal.AgentEventStore;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Public API of the insights module. Every read is for one supplier. */
@Component
public class InsightsApi {

  private final AgentEventStore store;

  InsightsApi(AgentEventStore store) {
    this.store = store;
  }

  /** The supplier's latest agent tool calls, newest first, at most {@code limit}. */
  public List<AgentEvent> recentAgentEvents(UUID supplierId, int limit) {
    return store.recent(supplierId, Math.max(1, Math.min(limit, 200)));
  }
}
