package com.agentshelf.agentgateway.internal.application;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What became of a basket sent to the marketplace: one quote per supplier, and the parts that were
 * refused with the reason, so the agent can correct and send them again.
 */
public record BasketResult(List<QuoteResult> quotes, List<Refused> refused) {

  /** {@code supplier} is missing when the products were not found. */
  public record Refused(@Nullable SupplierInfo supplier, List<String> productIds, String reason) {}
}
