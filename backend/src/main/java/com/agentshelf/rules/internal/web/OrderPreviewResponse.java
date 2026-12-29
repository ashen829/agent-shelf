package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.OrderLineQuote;
import com.agentshelf.rules.OrderQuote;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What an order would cost, and whether the supplier's rules accept it. */
record OrderPreviewResponse(
    List<OrderLineResponse> lines,
    MoneyResponse subtotal,
    @Schema(nullable = true, description = "Null: no minimum") @Nullable MoneyResponse minimumOrder,
    boolean meetsMinimum,
    @Schema(
            nullable = true,
            description = "As the supplier spells it when they deliver there; null when none given")
        @Nullable String deliveryArea,
    boolean deliversThere,
    @Schema(description = "True when the order meets every rule") boolean acceptable,
    @Schema(description = "When a quote made now would expire") Instant expiresAt) {

  /** One priced line of the order. */
  record OrderLineResponse(
      UUID productId,
      String sku,
      int quantity,
      MoneyResponse unitPrice,
      MoneyResponse total,
      @Schema(nullable = true) @Nullable Integer tierMinQuantity,
      boolean limitedByMaxDiscount,
      @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
          @Nullable Integer minimumQuantity,
      boolean meetsMinimumQuantity) {}

  static OrderPreviewResponse from(OrderQuote quote) {
    return new OrderPreviewResponse(
        quote.lines().stream().map(OrderPreviewResponse::line).toList(),
        MoneyResponse.from(quote.subtotal()),
        quote.minimumOrder() == null ? null : MoneyResponse.from(quote.minimumOrder()),
        quote.meetsMinimum(),
        quote.deliveryArea(),
        quote.deliversThere(),
        quote.acceptable(),
        quote.expiresAt());
  }

  private static OrderLineResponse line(OrderLineQuote line) {
    return new OrderLineResponse(
        line.productId(),
        line.sku(),
        line.price().quantity(),
        MoneyResponse.from(line.price().unitPrice()),
        MoneyResponse.from(line.price().total()),
        line.price().tierMinQuantity(),
        line.price().limitedByMaxDiscount(),
        line.minimumQuantity(),
        line.meetsMinimum());
  }
}
