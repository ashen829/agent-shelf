package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.ColumnMapping;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** 0-based column index in the file for each product field; null = not in the file. */
record ColumnMappingDto(
    @Schema(nullable = true) @Nullable Integer sku,
    @Schema(nullable = true) @Nullable Integer name,
    @Schema(nullable = true) @Nullable Integer description,
    @Schema(nullable = true) @Nullable Integer category,
    @Schema(nullable = true) @Nullable Integer unit,
    @Schema(nullable = true) @Nullable Integer price,
    @Schema(nullable = true) @Nullable Integer stockQty,
    @Schema(nullable = true) @Nullable Integer minOrderQty,
    @Schema(nullable = true) @Nullable Integer variantGroup,
    @Schema(nullable = true) @Nullable Integer locationName,
    @Schema(nullable = true) @Nullable Integer latitude,
    @Schema(nullable = true) @Nullable Integer longitude,
    @Schema(nullable = true, description = "One column with \"latitude, longitude\"")
        @Nullable Integer coordinates) {

  static ColumnMappingDto from(ColumnMapping m) {
    return new ColumnMappingDto(
        m.sku(),
        m.name(),
        m.description(),
        m.category(),
        m.unit(),
        m.price(),
        m.stockQty(),
        m.minOrderQty(),
        m.variantGroup(),
        m.locationName(),
        m.latitude(),
        m.longitude(),
        m.coordinates());
  }

  ColumnMapping toDomain() {
    return new ColumnMapping(
        sku,
        name,
        description,
        category,
        unit,
        price,
        stockQty,
        minOrderQty,
        variantGroup,
        locationName,
        latitude,
        longitude,
        coordinates);
  }
}
