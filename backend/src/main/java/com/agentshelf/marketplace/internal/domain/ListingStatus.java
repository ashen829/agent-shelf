package com.agentshelf.marketplace.internal.domain;

/** Where a listing is on its way to buyers (ADR 0029). Only {@link #LISTED} is public. */
public enum ListingStatus {
  /** Being written, or sent back by staff. */
  DRAFT,
  /** Waiting for staff to check the company. */
  IN_REVIEW,
  /** Public: buyers find the supplier. */
  LISTED,
  /** Checked, but taken down by the supplier. */
  UNLISTED,
  /** Taken down by staff. Only staff can lift it. */
  SUSPENDED
}
