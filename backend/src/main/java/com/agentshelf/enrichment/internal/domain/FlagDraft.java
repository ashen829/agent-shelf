package com.agentshelf.enrichment.internal.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A flag found by {@link FlagRules}, before it is saved. */
public record FlagDraft(
    FlagKind kind, UUID productId, @Nullable UUID otherProductId, String reason) {}
