package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceTier;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;

/**
 * "From {@code minQuantity} units, each costs {@code unitPrice}." The currency is the supplier's.
 */
record TierRequest(
    @NotNull @Min(2) @Max(PriceCalculator.MAX_QUANTITY) Integer minQuantity,
    @NotBlank
        @Pattern(
            regexp = "\\d{1,13}(\\.\\d{1,4})?",
            message = "must be a price like 12.50, with at most 4 decimal places")
        @Schema(type = "string", example = "12.50")
        String unitPrice) {

  PriceTier toTier(CurrencyCode currency) {
    return new PriceTier(minQuantity, new Money(new BigDecimal(unitPrice), currency));
  }
}
