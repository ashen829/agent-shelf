package com.agentshelf.connect.internal.domain;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An assistant that a buyer connected. */
public record Connection(
    UUID id,
    UUID buyerId,
    String clientId,
    String assistant,
    Set<String> scopes,
    Instant connectedAt,
    @Nullable Instant lastUsedAt) {}
