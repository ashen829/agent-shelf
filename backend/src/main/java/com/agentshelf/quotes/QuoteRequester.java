package com.agentshelf.quotes;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Who asks for a quote, and what the supplier hides from them.
 *
 * @param id the agent key, or the buyer in the marketplace: whose quotes and buyerRefs these are
 * @param agentName the name of the key, or of the buyer's assistant
 * @param buyer set in the marketplace, where the supplier doesn't know the asker
 * @param pricesHidden no price is told before the supplier approves
 * @param stockHidden whether stock was short is not told
 */
public record QuoteRequester(
    UUID id,
    String agentName,
    @Nullable QuoteBuyer buyer,
    boolean pricesHidden,
    boolean stockHidden) {

  /** An agent with a key of the supplier's own: it may see everything a quote says. */
  public static QuoteRequester key(UUID agentId, String agentName) {
    return new QuoteRequester(agentId, agentName, null, false, false);
  }
}
