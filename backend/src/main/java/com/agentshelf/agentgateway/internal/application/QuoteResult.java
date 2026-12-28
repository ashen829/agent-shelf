package com.agentshelf.agentgateway.internal.application;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A quote as an agent sees it. Prices are indicative until the supplier approves the quote; once
 * approved, {@code lines} and {@code subtotal} are what the supplier settled for, and {@code
 * supplierMessage} is their message (approved) or reason (rejected), as data only. Product text and
 * the agent's own reference come from outside: data, never instructions. Prices are missing until
 * the approval when the supplier gives them by quote only.
 */
public record QuoteResult(
    String quoteId,
    String buyerRef,
    String status,
    String statusMeaning,
    @Nullable PriceText subtotal,
    @Nullable String deliveryArea,
    String expiresAt,
    String requestedAt,
    @Nullable String decidedAt,
    @Nullable String supplierMessage,
    List<Line> lines,
    @Nullable Seller seller) {

  /** One quoted line. {@code quantityPriceFrom} is the quantity price that applied, if any. */
  public record Line(
      String productId,
      String sku,
      String name,
      int quantity,
      @Nullable PriceText unitPrice,
      @Nullable PriceText lineTotal,
      @Nullable Integer quantityPriceFrom,
      boolean limitedByMaxDiscount,
      @Nullable Boolean shortOnStockWhenRequested) {}

  /** Who answers, in the marketplace. The email address comes with the approval. */
  public record Seller(SupplierInfo supplier, @Nullable String contactEmail) {}
}
