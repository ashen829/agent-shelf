package com.agentshelf.agentgateway.internal.application;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of a buyer's quotes, without their lines. */
public record QuoteList(List<Entry> quotes, int page, int size, long totalItems, int totalPages) {

  /** {@code itemCount} is how many products were asked for; the prices follow the same rules. */
  public record Entry(
      QuoteResult quote, int itemCount, @Nullable String supplierName, int unreadMessages) {}
}
