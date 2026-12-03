package com.agentshelf.catalog;

/** What happened to a suggested change: applied, or left alone because it no longer fits. */
public enum SuggestedChangeResult {
  APPLIED,
  /**
   * Nothing changed: the product is gone or archived, the field no longer has the expected value,
   * or the new value breaks a product rule.
   */
  OUTDATED
}
