package com.agentshelf.insights;

import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One stored tool call of an agent, as the insights module shows it. */
public record AgentEvent(
    UUID id,
    UUID agentId,
    String agentName,
    String tool,
    @Nullable String query,
    @Nullable String category,
    @Nullable Integer resultCount,
    Outcome outcome,
    long durationMs,
    Instant createdAt) {}
