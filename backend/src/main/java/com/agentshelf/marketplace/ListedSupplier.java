package com.agentshelf.marketplace;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A public supplier, as staff last checked the company, and what it shows (ADR 0027, 0029).
 *
 * @param contactEmail only for buyers whose quote was approved
 * @param visitorsAllowed whether people without an account may find its products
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
    boolean locationsVisible,
    boolean visitorsAllowed) {

  /** What people without an account see of a supplier who allows them: no prices and no stock. */
  public ListedSupplier forVisitors() {
    return new ListedSupplier(
        supplierId,
        name,
        website,
        summary,
        city,
        country,
        null,
        false,
        false,
        locationsVisible,
        visitorsAllowed);
  }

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
        locationsVisible,
        visitorsAllowed);
  }
}
