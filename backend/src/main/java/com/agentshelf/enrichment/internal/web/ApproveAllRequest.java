package com.agentshelf.enrichment.internal.web;

import com.agentshelf.enrichment.internal.domain.SuggestionField;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** Which pending suggestions of a job to approve. Everything optional: empty means all. */
record ApproveAllRequest(
    @Schema(nullable = true, description = "Only this field") @Nullable SuggestionField field,
    @Schema(nullable = true, description = "Only suggestions at least this sure, 0 to 1")
        @DecimalMin("0")
        @DecimalMax("1")
        @Nullable BigDecimal minConfidence) {}
