package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.ProductLocation;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Where a product is (ADR 0022). Buyers' agents see it, so it is a business location. Coordinates
 * are rounded to 6 decimal places.
 */
@Schema(name = "ProductLocation")
record LocationDto(
    @Schema(description = "A place name buyers read, like \"Peradeniya Road, Kandy\"")
        @NotBlank
        @Size(max = 200)
        String name,
    @Schema(example = "7.290572") @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
    @Schema(example = "80.633728") @NotNull @DecimalMin("-180") @DecimalMax("180")
        BigDecimal longitude) {

  static @Nullable LocationDto from(@Nullable ProductLocation location) {
    return location == null
        ? null
        : new LocationDto(location.name(), location.latitude(), location.longitude());
  }
}
