package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.PriceTier;
import com.agentshelf.rules.internal.application.TierView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A product's quantity prices, lowest quantity first, with its base price and the edit version. */
record TiersResponse(
    UUID productId,
    MoneyResponse basePrice,
    @Schema(nullable = true, description = "Null when no quantity prices were ever saved")
        @Nullable Long version,
    List<TierResponse> tiers,
    @Schema(
            nullable = true,
            description = "The supplier's maximum discount in percent; null when there is none",
            example = "20")
        @Nullable String maxDiscountPercent,
    @Schema(
            nullable = true,
            description = "The lowest unit price the maximum discount allows for this product")
        @Nullable MoneyResponse lowestAllowedPrice) {

  /** One quantity price. */
  record TierResponse(int minQuantity, MoneyResponse unitPrice) {}

  static TiersResponse from(UUID productId, TierView view) {
    return new TiersResponse(
        productId,
        MoneyResponse.from(view.basePrice()),
        view.version(),
        view.tiers().stream().map(TiersResponse::tier).toList(),
        view.maxDiscountPercent() == null ? null : view.maxDiscountPercent().toPlainString(),
        view.lowestAllowedPrice() == null ? null : MoneyResponse.from(view.lowestAllowedPrice()));
  }

  private static TierResponse tier(PriceTier tier) {
    return new TierResponse(tier.minQuantity(), MoneyResponse.from(tier.unitPrice()));
  }
}
