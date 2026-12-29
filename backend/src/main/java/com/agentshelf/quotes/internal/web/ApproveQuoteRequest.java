package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.LineDecision;
import com.agentshelf.quotes.internal.domain.QuoteRules;
import com.agentshelf.rules.PriceCalculator;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The supplier approves a quote, or offers other terms. A line of the quote that is not listed is
 * removed.
 */
record ApproveQuoteRequest(
    @Schema(description = "The version you loaded, to detect lost updates") @NotNull Long version,
    @Schema(description = "The lines to approve or offer, with the supplier's quantity and price")
        @NotEmpty
        @Size(max = PriceCalculator.MAX_ORDER_LINES)
        List<@NotNull @Valid Line> lines,
    @Schema(nullable = true, description = "A message the agent will see")
        @Nullable
        @Size(max = QuoteRules.MAX_MESSAGE)
        String message) {

  /** One approved line. */
  record Line(
      @NotNull UUID productId,
      @NotNull @Min(1) @Max(PriceCalculator.MAX_QUANTITY) Integer quantity,
      @Schema(type = "string", example = "185.50", description = "Unit price, above 0")
          @NotNull
          @Pattern(
              regexp = "\\d{1,13}(\\.\\d{1,4})?",
              message = "must be an amount like 185 or 185.50, with at most 4 decimal places")
          String unitPrice) {}

  List<LineDecision> decisions() {
    return lines.stream()
        .map(l -> new LineDecision(l.productId(), l.quantity(), new BigDecimal(l.unitPrice())))
        .toList();
  }
}
