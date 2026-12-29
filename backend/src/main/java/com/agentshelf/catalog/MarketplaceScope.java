package com.agentshelf.catalog;

import java.util.Set;
import java.util.UUID;

/**
 * Which suppliers a marketplace search may touch, and which of them show their prices and locations
 * (ADR 0027). What a supplier hides must not be guessable either, so the search needs to know.
 *
 * @param stockShown suppliers of whom the reader is told what is in stock; for the others the order
 *     must not tell either
 */
public record MarketplaceScope(
    Set<UUID> suppliers, Set<UUID> pricesShown, Set<UUID> locationsShown, Set<UUID> stockShown) {

  public MarketplaceScope {
    suppliers = Set.copyOf(suppliers);
    pricesShown = Set.copyOf(pricesShown);
    locationsShown = Set.copyOf(locationsShown);
    stockShown = Set.copyOf(stockShown);
  }
}
