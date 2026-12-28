package com.agentshelf.marketplace.internal.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** Which version of the listing the supplier is looking at. */
record ListingVersionRequest(
    @Schema(description = "The version you loaded, to detect lost updates") @NotNull
        Long version) {}
