package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.application.CreatedKey;
import io.swagger.v3.oas.annotations.media.Schema;

/** A new agent key. This is the only time {@code key} is shown. */
record CreatedAgentKeyResponse(
    AgentKeyResponse agent,
    @Schema(description = "The full key. Shown once: it can't be looked up again") String key) {

  static CreatedAgentKeyResponse from(CreatedKey created) {
    return new CreatedAgentKeyResponse(AgentKeyResponse.from(created.agent()), created.key());
  }

  @Override
  public String toString() {
    return "CreatedAgentKeyResponse[agent=" + agent.id() + "]";
  }
}
