package com.agentshelf.enrichment.internal.domain;

/** What a flag points out. Flags are hints for the supplier: they never change a product. */
public enum FlagKind {
  /** Two active products with nearly the same name. */
  DUPLICATE,
  /** A price of zero, or far from what similar products cost. */
  ODD_PRICE
}
