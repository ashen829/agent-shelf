package com.agentshelf.quotes;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * How many of an agent's quotes are in each state, for quotes created in a period. {@code pending}
 * includes offers the buyer hasn't answered, {@code declined} are offers the buyer didn't want, and
 * {@code expired} includes pending quotes that ran out of time. {@code agentName} is the name the
 * agent key had when its latest quote was asked for. {@code agentId} is null for the quotes of all
 * marketplace buyers together.
 */
public record AgentQuoteStats(
    @Nullable UUID agentId,
    String agentName,
    long pending,
    long approved,
    long rejected,
    long declined,
    long expired) {

  public long total() {
    return pending + approved + rejected + declined + expired;
  }
}
