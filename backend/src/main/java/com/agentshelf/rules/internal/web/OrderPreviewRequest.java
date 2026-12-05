package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.internal.domain.SettingsRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** An order to try against the supplier's rules. Nothing is saved. */
record OrderPreviewRequest(
    @NotNull @Size(min = 1, max = PriceCalculator.MAX_ORDER_LINES)
        List<@NotNull @Valid OrderLineRequest> lines,
    @Schema(nullable = true, description = "Where the order would go")
        @Nullable
        @Size(max = SettingsRules.MAX_AREA_LENGTH)
        String deliveryArea) {}
