package com.agentshelf.enrichment.internal.web;

import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.application.SuggestionView;
import com.agentshelf.enrichment.internal.domain.ProductSuggestion;
import com.agentshelf.enrichment.internal.domain.SuggestionField;
import com.agentshelf.enrichment.internal.domain.SuggestionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One suggested change to one product field, with the product it is about. */
record SuggestionResponse(
    UUID id,
    UUID productId,
    @Schema(nullable = true, description = "The product's SKU now; empty if the product is gone")
        @Nullable String productSku,
    @Schema(nullable = true, description = "The product's name now; empty if the product is gone")
        @Nullable String productName,
    SuggestionField field,
    @Schema(
            nullable = true,
            description = "The custom field's key, when field is ATTRIBUTE",
            example = "mileage")
        @Nullable String attributeKey,
    @Schema(
            nullable = true,
            description = "The custom field's label and unit, when field is ATTRIBUTE",
            example = "Mileage (km)")
        @Nullable String attributeLabel,
    @Schema(nullable = true) @Nullable String oldValue,
    String newValue,
    String reason,
    @Schema(description = "0 to 1, how sure the model is", example = "0.85") BigDecimal confidence,
    SuggestionStatus status) {

  static SuggestionResponse from(SuggestionView view) {
    return from(view.suggestion(), view.product());
  }

  private static SuggestionResponse from(ProductSuggestion s, @Nullable ProductSnapshot product) {
    return new SuggestionResponse(
        s.id(),
        s.productId(),
        product == null ? null : product.sku(),
        product == null ? null : product.name(),
        s.field(),
        s.attributeKey(),
        s.attributeLabel(),
        s.oldValue(),
        s.newValue(),
        s.reason(),
        s.confidence(),
        s.status());
  }
}
