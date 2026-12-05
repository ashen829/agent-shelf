package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.internal.domain.QuoteRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The supplier rejects a quote and tells the agent why. */
record RejectQuoteRequest(
    @Schema(description = "The version you loaded, to detect lost updates") @NotNull Long version,
    @Schema(description = "Why the quote is rejected. The agent will see this.")
        @NotBlank
        @Size(max = QuoteRules.MAX_MESSAGE)
        String reason) {}
