package com.agentshelf.quotes;

/**
 * Where a quote stands. {@code EXPIRED} is also what a {@code PENDING} quote past its time shows.
 */
public enum QuoteStatus {
  PENDING,
  APPROVED,
  REJECTED,
  EXPIRED
}
