package com.agentshelf.marketplace.internal.application;

import com.agentshelf.marketplace.internal.domain.ListingStatus;
import java.util.EnumSet;
import java.util.Set;

/** Which listings the staff console shows. */
public enum ReviewFilter {
  /** A first review, or changed company details of a checked listing. */
  WAITING(EnumSet.allOf(ListingStatus.class)),
  LISTED(EnumSet.of(ListingStatus.LISTED)),
  UNLISTED(EnumSet.of(ListingStatus.UNLISTED)),
  SUSPENDED(EnumSet.of(ListingStatus.SUSPENDED)),
  ALL(EnumSet.allOf(ListingStatus.class));

  private final Set<ListingStatus> statuses;

  ReviewFilter(Set<ListingStatus> statuses) {
    this.statuses = Set.copyOf(statuses);
  }

  Set<ListingStatus> statuses() {
    return statuses;
  }
}
