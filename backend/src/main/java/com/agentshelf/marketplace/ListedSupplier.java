package com.agentshelf.marketplace;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A public supplier, as staff last checked the company, and what it shows (ADR 0027, 0029).
 *
 * @param contactEmail only for buyers whose quote was approved
 * @param visitorsAllowed whether people without an account may find its products
 * @param visitorsSeePrices whether the storefront shows them its prices, and what is in stock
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
    boolean visitorsAllowed,
    boolean visitorsSeePrices) {

  /** What the chat shows people without an account: no prices and no stock. */
  public ListedSupplier forVisitors() {
    return without(false);
  }

  /** What the storefront shows everyone (ADR 0035): prices only if the supplier wants that. */
  public ListedSupplier forShoppers() {
    return without(pricesVisible && visitorsSeePrices);
  }

  private ListedSupplier without(boolean prices) {
    return new ListedSupplier(
        supplierId,
        name,
        website,
        summary,
        city,
        country,
        null,
        prices,
        false,
        locationsVisible,
        visitorsAllowed,
        visitorsSeePrices);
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
        visitorsAllowed,
        visitorsSeePrices);
  }
}
