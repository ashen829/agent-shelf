package com.agentshelf.agentgateway.internal.application;

import java.util.List;

/** A page of search results. */
public record SearchResult(
    List<ProductHit> products, int page, int size, long totalProducts, int totalPages) {}
