package com.agentshelf.quotes;

/** The two sides of a marketplace quote. */
public enum QuoteSide {
  BUYER,
  SUPPLIER;

  public QuoteSide other() {
    return this == BUYER ? SUPPLIER : BUYER;
  }
}
