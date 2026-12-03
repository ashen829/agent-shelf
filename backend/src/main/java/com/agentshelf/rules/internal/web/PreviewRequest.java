package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.internal.domain.TierRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What would these quantities cost? With quantity prices that are not saved yet, or the saved ones.
 */
record PreviewRequest(
    @NotNull UUID productId,
    @Schema(nullable = true, description = "Quantity prices to try; null means the saved ones")
        @Nullable
        @Size(max = TierRules.MAX_TIERS)
        List<@NotNull @Valid TierRequest> tiers,
    @NotNull @Size(min = 1, max = 12)
        List<@NotNull @Min(1) @Max(PriceCalculator.MAX_QUANTITY) Integer> quantities) {}
