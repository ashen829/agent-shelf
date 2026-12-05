package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.internal.domain.TierRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The whole list of quantity prices of a product. An empty list removes them all. */
record SaveTiersRequest(
    @NotNull @Size(max = TierRules.MAX_TIERS) List<@NotNull @Valid TierRequest> tiers,
    @Schema(
            nullable = true,
            description =
                "The version you loaded, to detect lost updates; null if none were saved yet")
        @Nullable Long version) {}
