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
    List<Tier> tiers) {

  record Tier(int minQuantity, MoneyResponse unitPrice) {}

  static TiersResponse from(UUID productId, TierView view) {
    return new TiersResponse(
        productId,
        MoneyResponse.from(view.basePrice()),
        view.version(),
        view.tiers().stream().map(TiersResponse::tier).toList());
  }

  private static Tier tier(PriceTier tier) {
    return new Tier(tier.minQuantity(), MoneyResponse.from(tier.unitPrice()));
  }
}
