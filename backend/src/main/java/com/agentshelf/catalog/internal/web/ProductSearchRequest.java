package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.application.AttributeFilters;
import com.agentshelf.catalog.internal.application.ProductSearch;
import com.agentshelf.catalog.internal.application.ProductSort;
import com.agentshelf.catalog.internal.application.StockFilter;
import com.agentshelf.catalog.internal.domain.ProductStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The product list's query, with filters on custom field values that a URL can't type well. */
record ProductSearchRequest(
    @Schema(nullable = true, defaultValue = "ACTIVE") @Nullable ProductStatus status,
    @Schema(
            nullable = true,
            description = "Words that must all appear in the SKU, name, category or field values")
        @Nullable
        @Size(max = ProductSearch.MAX_TEXT_LENGTH)
        String q,
    @Schema(nullable = true, description = "Exact category name; required with filters")
        @Nullable
        @Size(max = 100)
        String category,
    @Schema(nullable = true) @Nullable StockFilter stock,
    @Schema(nullable = true, defaultValue = "NAME") @Nullable ProductSort sort,
    @Schema(nullable = true, defaultValue = "0") @Nullable @Min(0) Integer page,
    @Schema(nullable = true, defaultValue = "20") @Nullable @Min(1) @Max(100) Integer size,
    @Schema(
            nullable = true,
            description =
                "Filters on the category's fields, by field key: a value (exact; text ignoring"
                    + " case), a list (any of these choices), or {\"min\": …, \"max\": …} for"
                    + " numbers and dates. At most 10.")
        @Nullable
        @Size(max = AttributeFilters.MAX_FILTERS)
        Map<String, @Nullable Object> filters) {}
