package com.agentshelf.agentgateway;

/** Who reads the marketplace. */
public enum MarketAudience {
  /** Signed in: every listed supplier, and of each what it shows. */
  BUYER,
  /**
   * Without an account: only suppliers who allow it, few products at a time, and no prices or stock
   * (ADR 0034).
   */
  VISITOR,
  /**
   * Anyone, in the storefront: only suppliers who allow visitors, with prices and whether a product
   * is in stock where they allow that too (ADR 0035).
   */
  SHOPPER
}
