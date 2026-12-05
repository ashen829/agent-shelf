package com.agentshelf.agentgateway.internal.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A new agent key. */
record CreateAgentKeyRequest(
    @Schema(description = "What the key is for, for example the buyer or the agent's name")
        @NotBlank
        @Size(max = 200)
        String name) {}
