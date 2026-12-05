package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.domain.BuyerAgent;

/** A new agent and its key, the only time the key is available. */
public record CreatedKey(BuyerAgent agent, String key) {
  @Override
  public String toString() {
    return "CreatedKey[agent=" + agent.id() + "]";
  }
}
