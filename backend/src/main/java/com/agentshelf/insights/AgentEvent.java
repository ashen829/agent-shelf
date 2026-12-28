package com.agentshelf.insights;

import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import java.time.Instant;
import java.util.Map;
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
    Map<String, String> filters,
    boolean nearPlace,
    @Nullable Integer resultCount,
    Outcome outcome,
    long durationMs,
    Instant createdAt) {}
