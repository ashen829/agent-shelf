package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.domain.AgentStatus;
import com.agentshelf.agentgateway.internal.domain.BuyerAgent;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An agent key as listed: never the key itself, only its first characters. */
record AgentKeyResponse(
    UUID id,
    String name,
    @Schema(description = "The first characters of the key, to tell keys apart") String keyPrefix,
    AgentStatus status,
    Instant createdAt,
    @Schema(nullable = true, description = "When the key was revoked; null while it works")
        @Nullable Instant revokedAt,
    @Schema(
            nullable = true,
            description = "When the key was last used (to the minute); null if it never was")
        @Nullable Instant lastUsedAt) {

  static AgentKeyResponse from(BuyerAgent agent) {
    return new AgentKeyResponse(
        agent.id(),
        agent.name(),
        agent.keyPrefix(),
        agent.status(),
        agent.createdAt(),
        agent.revokedAt(),
        agent.lastUsedAt());
  }
}
