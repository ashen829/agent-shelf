package com.agentshelf.enrichment.internal.application;

import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.domain.ProductSuggestion;
import org.jspecify.annotations.Nullable;

/** A suggestion with the product it is about, as that product is now (null if it is gone). */
public record SuggestionView(ProductSuggestion suggestion, @Nullable ProductSnapshot product) {}
