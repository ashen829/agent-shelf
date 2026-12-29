package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.ProductDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** Create or edit a product. The currency is always the supplier's own. */
record ProductRequest(
    @NotBlank
        @Pattern(
            regexp = "[A-Za-z0-9][A-Za-z0-9._/-]{0,63}",
            message = "must be 1 to 64 letters, digits or . _ / - (no spaces)")
        String sku,
    @NotBlank @Size(max = 200) String name,
    @Schema(nullable = true) @Nullable @Size(max = 2000) String description,
    @Schema(nullable = true) @Nullable @Size(max = 100) String category,
    @Schema(nullable = true) @Nullable @Size(max = 30) String unit,
    @NotBlank
        @Pattern(
            regexp = "\\d{1,13}(\\.\\d{1,4})?",
            message = "must be a price like 12.50, with at most 4 decimal places")
        @Schema(type = "string", example = "12.50")
        String price,
    @NotNull @Min(0) @Max(2_000_000_000) Integer stockQty,
    @Schema(
            nullable = true,
            description =
                "The smallest quantity you sell. Replaced on every save: leave out for no minimum")
        @Nullable
        @Min(1)
        @Max(ProductDetails.MAX_MIN_ORDER_QTY)
        Integer minOrderQty,
    @Schema(
            nullable = true,
            description =
                "The same text on products of one category makes them variants of each other."
                    + " Replaced on every save: leave out for none")
        @Nullable
        @Size(max = ProductDetails.MAX_VARIANT_GROUP)
        String variantGroup,
    @Schema(
            nullable = true,
            description =
                "Custom field values by field key (ADR 0020): text, a number as decimal text such"
                    + " as \"12.5\", true or false, a date like \"2025-03-31\", a choice, or a list"
                    + " of choices. When adding, leave out for none. When editing, leave out to keep"
                    + " the values that still fit the category; send them to replace all values.")
        @Nullable
        @Size(max = 50)
        Map<String, @Nullable Object> attributes,
    @Schema(
            nullable = true,
            description =
                "Where the product is. Replaced on every save: leave out or send null for none.")
        @Nullable
        @Valid
        LocationDto location,
    @Schema(
            nullable = true,
            description = "Required when editing: the version you loaded, to detect lost updates")
        @Nullable Long version) {}
