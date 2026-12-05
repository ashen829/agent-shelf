package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.PriceQuote;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What each asked quantity costs, and which quantity price applied. */
record PreviewResponse(MoneyResponse basePrice, List<Quote> quotes) {

  record Quote(
      int quantity,
      MoneyResponse unitPrice,
      MoneyResponse total,
      @Schema(nullable = true, description = "The quantity price that applied; null: base price")
          @Nullable Integer tierMinQuantity) {}

  static PreviewResponse from(List<PriceQuote> quotes) {
    return new PreviewResponse(
        MoneyResponse.from(quotes.getFirst().basePrice()),
        quotes.stream()
            .map(q ->
                new Quote(
                    q.quantity(),
                    MoneyResponse.from(q.unitPrice()),
                    MoneyResponse.from(q.total()),
                    q.tierMinQuantity()))
            .toList());
  }
}
