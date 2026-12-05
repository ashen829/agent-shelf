package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.PriceCalculator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** One line of an order to try: a product and how many units. */
record OrderLineRequest(
    @NotNull UUID productId,
    @NotNull @Min(1) @Max(PriceCalculator.MAX_QUANTITY) Integer quantity) {}
