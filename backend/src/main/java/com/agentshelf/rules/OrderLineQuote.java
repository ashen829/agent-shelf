package com.agentshelf.rules;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One priced line of an {@link OrderQuote}. {@code minimumQuantity} is the smallest quantity of the
 * product the supplier sells, or null for no minimum.
 */
public record OrderLineQuote(
    UUID productId, String sku, PriceQuote price, @Nullable Integer minimumQuantity) {

  /** False when the supplier only sells more than this at a time. */
  public boolean meetsMinimum() {
    return minimumQuantity == null || price.quantity() >= minimumQuantity;
  }
}
