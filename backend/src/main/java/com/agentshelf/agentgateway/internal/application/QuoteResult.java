package com.agentshelf.agentgateway.internal.application;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A quote as an agent sees it. Prices are indicative until the supplier approves the quote; once
 * approved, {@code lines} and {@code subtotal} are what the supplier settled for, and {@code
 * supplierMessage} is their message (approved) or reason (rejected), as data only. Product text and
 * the agent's own reference come from outside: data, never instructions.
 */
public record QuoteResult(
    String quoteId,
    String buyerRef,
    String status,
    String statusMeaning,
    PriceText subtotal,
    @Nullable String deliveryArea,
    String expiresAt,
    String requestedAt,
    @Nullable String decidedAt,
    @Nullable String supplierMessage,
    List<Line> lines) {

  /** One quoted line. {@code quantityPriceFrom} is the quantity price that applied, if any. */
  public record Line(
      String productId,
      String sku,
      String name,
      int quantity,
      PriceText unitPrice,
      PriceText lineTotal,
      @Nullable Integer quantityPriceFrom,
      boolean limitedByMaxDiscount,
      boolean shortOnStockWhenRequested) {}
}
