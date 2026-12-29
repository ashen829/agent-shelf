package com.agentshelf.agentgateway.internal.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A page of a buyer's saved products, newest first. */
public record SavedList(List<Entry> items, int page, int size, long totalItems, int totalPages) {

  /** {@code product} is how a search shows it now; null when buyers can no longer find it. */
  public record Entry(UUID productId, String name, Instant savedAt, @Nullable ProductHit product) {}
}
