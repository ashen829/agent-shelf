package com.agentshelf.quotes.internal.web;

import com.agentshelf.quotes.QuoteItemView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One quoted line as it was when the agent asked. */
record QuoteItemResponse(
    UUID productId,
    @Schema(description = "From the supplier's price list at request time") String sku,
    @Schema(description = "From the supplier's price list at request time") String name,
    int quantity,
    MoneyResponse unitPrice,
    MoneyResponse lineTotal,
    @Schema(nullable = true, description = "The quantity price that applied; null: base price")
        @Nullable Integer tierMinQuantity,
    @Schema(description = "True when the price was held at the supplier's maximum discount")
        boolean limitedByMaxDiscount,
    @Schema(description = "Units in stock when the quote was requested") int stockAtRequest,
    @Schema(description = "True when the stock then was below the quantity asked for")
        boolean shortOnStock,
    @Schema(description = "True when the supplier left this line out of the approval or offer")
        boolean removed,
    @Schema(nullable = true, description = "The quantity approved or offered")
        @Nullable Integer finalQuantity,
    @Schema(nullable = true, description = "The unit price approved or offered")
        @Nullable MoneyResponse finalUnitPrice,
    @Schema(nullable = true, description = "The line total approved or offered")
        @Nullable MoneyResponse finalLineTotal) {

  static QuoteItemResponse from(QuoteItemView item) {
    return new QuoteItemResponse(
        item.productId(),
        item.sku(),
        item.name(),
        item.quantity(),
        MoneyResponse.from(item.unitPrice()),
        MoneyResponse.from(item.lineTotal()),
        item.tierMinQuantity(),
        item.limitedByMaxDiscount(),
        item.stockAtRequest(),
        item.shortOnStock(),
        item.removed(),
        item.finalQuantity(),
        item.finalUnitPrice() == null ? null : MoneyResponse.from(item.finalUnitPrice()),
        item.finalLineTotal() == null ? null : MoneyResponse.from(item.finalLineTotal()));
  }
}
