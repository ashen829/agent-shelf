package com.agentshelf.marketplace;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A public supplier, as staff last checked the company, and what it shows (ADR 0027, 0029).
 *
 * @param contactEmail only for buyers whose quote was approved
 */
public record ListedSupplier(
    UUID supplierId,
    String name,
    @Nullable String website,
    @Nullable String summary,
    @Nullable String city,
    @Nullable String country,
    @Nullable String contactEmail,
    boolean pricesVisible,
    boolean stockVisible,
    boolean locationsVisible) {

  ListedSupplier withoutContact() {
    return new ListedSupplier(
        supplierId,
        name,
        website,
        summary,
        city,
        country,
        null,
        pricesVisible,
        stockVisible,
        locationsVisible);
  }
}
