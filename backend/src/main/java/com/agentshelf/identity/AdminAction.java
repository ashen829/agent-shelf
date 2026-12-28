package com.agentshelf.identity;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One line of the admin log: who did what to whom, when and why.
 *
 * @param action a short constant like {@code LISTING_APPROVED}
 * @param targetName readable name of the target at that moment
 */
public record AdminAction(
    UUID id,
    String adminEmail,
    String action,
    UUID targetId,
    String targetName,
    @Nullable String reason,
    Instant createdAt) {}
