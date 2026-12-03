package com.agentshelf.enrichment.internal.domain;

/**
 * Every suggestion starts as PENDING. Only the supplier moves it on: APPROVED (the product was
 * changed), REJECTED (nothing changed), or OUTDATED (approving no longer fits the product).
 */
public enum SuggestionStatus {
  PENDING,
  APPROVED,
  REJECTED,
  OUTDATED
}
