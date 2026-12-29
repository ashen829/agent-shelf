package com.agentshelf.quotes;

import java.util.UUID;

/**
 * One side of a quote: the signed-in buyer, or the signed-in user's supplier. Never made from what
 * a request says.
 */
public record QuoteParty(QuoteSide side, UUID id) {

  public static QuoteParty buyer(UUID buyerId) {
    return new QuoteParty(QuoteSide.BUYER, buyerId);
  }

  public static QuoteParty supplier(UUID supplierId) {
    return new QuoteParty(QuoteSide.SUPPLIER, supplierId);
  }
}
