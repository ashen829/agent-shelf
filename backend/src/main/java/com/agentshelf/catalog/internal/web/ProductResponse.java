package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record ProductResponse(
    UUID id,
    String sku,
    String name,
    @Schema(nullable = true) @Nullable String description,
    @Schema(nullable = true) @Nullable String category,
    @Schema(nullable = true) @Nullable UUID categoryId,
    @Schema(
            description =
                "Custom field values by field key. Numbers are decimal text, like prices; several"
                    + " choices are a list.")
        Map<String, Object> attributes,
    @Schema(nullable = true) @Nullable String unit,
    @Schema(nullable = true) @Nullable LocationDto location,
    MoneyResponse price,
    int stockQty,
    @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
        @Nullable Integer minOrderQty,
    @Schema(nullable = true, description = "Shared by the variants of one product")
        @Nullable String variantGroup,
    ProductStatus status,
    long version,
    Instant updatedAt) {

  static ProductResponse from(Product p) {
    return new ProductResponse(
        p.id(),
        p.sku(),
        p.name(),
        p.description(),
        p.category(),
        p.categoryId(),
        p.attributes().toApi(),
        p.unit(),
        LocationDto.from(p.location()),
        MoneyResponse.from(p.price()),
        p.stockQty(),
        p.minOrderQty(),
        p.variantGroup(),
        p.status(),
        p.version(),
        p.updatedAt());
  }
}
