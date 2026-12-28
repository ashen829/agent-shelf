package com.agentshelf.marketplace;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Staff decided something about a supplier's listing: the supplier gets an email.
 *
 * @param companyName the name on the listing
 * @param message what staff wrote to the supplier, when they wrote something
 */
public record ListingDecided(
    UUID supplierId, Decision decision, String companyName, @Nullable String message) {

  public enum Decision {
    /** Checked: the listing is public. */
    APPROVED,
    /** The changed company details of a checked listing are now shown. */
    CHANGES_APPROVED,
    /** Not accepted; back to the supplier. */
    SENT_BACK,
    /** The changed company details were not accepted; the old ones stay. */
    CHANGES_REFUSED,
    SUSPENDED,
    /** No longer suspended; the supplier can put the listing back. */
    LIFTED
  }
}
