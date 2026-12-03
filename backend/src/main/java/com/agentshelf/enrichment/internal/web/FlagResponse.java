package com.agentshelf.enrichment.internal.web;

import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.application.FlagView;
import com.agentshelf.enrichment.internal.domain.FlagKind;
import com.agentshelf.enrichment.internal.domain.FlagStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A hint about a product: a possible duplicate, or an odd price. It never changes anything. */
record FlagResponse(
    UUID id,
    FlagKind kind,
    UUID productId,
    @Schema(nullable = true, description = "The product's SKU now; empty if it is gone")
        @Nullable String productSku,
    @Schema(nullable = true, description = "The product's name now; empty if it is gone")
        @Nullable String productName,
    @Schema(nullable = true, description = "For a duplicate: the product it looks like")
        @Nullable UUID otherProductId,
    @Schema(nullable = true) @Nullable String otherProductSku,
    @Schema(nullable = true) @Nullable String otherProductName,
    String reason,
    FlagStatus status) {

  static FlagResponse from(FlagView view) {
    ProductSnapshot product = view.product();
    ProductSnapshot other = view.other();
    return new FlagResponse(
        view.flag().id(),
        view.flag().kind(),
        view.flag().productId(),
        product == null ? null : product.sku(),
        product == null ? null : product.name(),
        view.flag().otherProductId(),
        other == null ? null : other.sku(),
        other == null ? null : other.name(),
        view.flag().reason(),
        view.flag().status());
  }
}
