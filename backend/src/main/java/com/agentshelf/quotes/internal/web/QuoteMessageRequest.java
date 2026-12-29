package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.internal.domain.QuoteRules;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record QuoteMessageRequest(
    @Schema(description = "Plain text, shown to the buyer as it is")
        @NotBlank
        @Size(max = QuoteRules.MAX_MESSAGE)
        String text) {}
