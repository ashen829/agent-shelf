package com.agentshelf.quotes;

import java.util.UUID;

/**
 * How many of an agent's quotes are in each state, for quotes created in a period. {@code expired}
 * includes pending quotes that ran out of time. {@code agentName} is the name the agent key had
 * when its latest quote was asked for.
 */
public record AgentQuoteStats(
    UUID agentId, String agentName, long pending, long approved, long rejected, long expired) {

  public long total() {
    return pending + approved + rejected + expired;
  }
}
