package com.agentshelf.agentgateway;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/** What to look for in the marketplace, exactly as asked: untrusted and unchecked. */
public record MarketSearch(
    @Nullable String query,
    @Nullable String category,
    @Nullable String maxPrice,
    @Nullable String currency,
    @Nullable Map<String, @Nullable Object> filters,
    @Nullable Double latitude,
    @Nullable Double longitude,
    @Nullable Double radiusKm) {}
