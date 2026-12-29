package com.agentshelf.catalog;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * What a visitor of the storefront chooses on top of a search (ADR 0035). Prices and stock count
 * only for suppliers who show them.
 *
 * @param currency the currency of the prices and of the price order; needed with either
 * @param minPrice lowest price for one unit
 * @param grouped show variants of a product once (ADR 0040)
 */
public record MarketplaceChoice(
    @Nullable String currency,
    @Nullable BigDecimal minPrice,
    boolean inStockOnly,
    boolean grouped,
    Order order) {

  public enum Order {
    /** The published order (ADR 0027). */
    BEST_MATCH,
    /** By the price of one unit; products without a price in this currency come last. */
    PRICE_LOW,
    PRICE_HIGH,
    NEWEST
  }

  /** Nothing chosen, every variant: only the currency of the search's own price limit. */
  public static MarketplaceChoice none(@Nullable String currency) {
    return new MarketplaceChoice(currency, null, false, false, Order.BEST_MATCH);
  }

  /** Nothing chosen, and variants of a product once. */
  public static MarketplaceChoice grouped(@Nullable String currency) {
    return new MarketplaceChoice(currency, null, false, true, Order.BEST_MATCH);
  }
}
