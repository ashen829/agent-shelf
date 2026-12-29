package com.agentshelf.quotes;

/**
 * Where a quote stands. {@code OFFERED}: the supplier offered other terms and a marketplace buyer
 * has to answer; that ends in {@code APPROVED} or {@code DECLINED} (ADR 0038). {@code EXPIRED} is
 * also what a {@code PENDING} or {@code OFFERED} quote past its time shows.
 */
public enum QuoteStatus {
  PENDING,
  OFFERED,
  APPROVED,
  REJECTED,
  DECLINED,
  EXPIRED;

  /** Whether a marketplace buyer and the supplier can write to each other in this state. */
  public boolean takesMessages() {
    return switch (this) {
      case PENDING, OFFERED, APPROVED -> true;
      case REJECTED, DECLINED, EXPIRED -> false;
    };
  }
}
