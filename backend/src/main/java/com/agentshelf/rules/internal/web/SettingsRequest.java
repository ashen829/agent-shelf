package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.internal.domain.SettingsRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** All of the supplier's order rules. Money is in the supplier's currency. */
record SettingsRequest(
    @Schema(nullable = true, type = "string", example = "5000", description = "Null: no minimum")
        @Nullable
        @Pattern(
            regexp = "\\d{1,13}(\\.\\d{1,4})?",
            message = "must be an amount like 5000 or 4999.50, with at most 4 decimal places")
        String minimumOrder,
    @Schema(nullable = true, type = "string", example = "20", description = "Null: no limit")
        @Nullable
        @Pattern(
            regexp = "\\d{1,2}(\\.\\d{1,2})?",
            message = "must be a percentage like 20 or 12.5")
        String maxDiscountPercent,
    @NotNull @Min(1) @Max(SettingsRules.MAX_EXPIRY_DAYS) Integer quoteExpiryDays,
    @Schema(description = "Areas the supplier delivers to; an empty list means anywhere")
        @NotNull
        @Size(max = SettingsRules.MAX_AREAS)
        List<@NotNull @Size(min = 1, max = SettingsRules.MAX_AREA_LENGTH) String> deliveryAreas,
    @Schema(
            nullable = true,
            description = "The version you loaded, to detect lost updates; null if never saved")
        @Nullable Long version) {}
