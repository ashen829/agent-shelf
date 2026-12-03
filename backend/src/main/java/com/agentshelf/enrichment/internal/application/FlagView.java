package com.agentshelf.enrichment.internal.application;

import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.domain.ProductFlag;
import org.jspecify.annotations.Nullable;

/** A flag with the product(s) it is about, as they are now (null if gone). */
public record FlagView(
    ProductFlag flag, @Nullable ProductSnapshot product, @Nullable ProductSnapshot other) {}
