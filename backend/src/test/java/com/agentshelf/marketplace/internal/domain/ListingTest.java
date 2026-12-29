package com.agentshelf.marketplace.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class ListingTest {

  private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

  private static ListingProfile profile(String name) {
    return profile(name, "sales@example.com");
  }

  private static ListingProfile profile(String name, String contactEmail) {
    return new ListingProfile(
        name,
        "https://example.com",
        "PV 1",
        "Pipes.",
        "Colombo",
        "LK",
        contactEmail,
        true,
        false,
        false,
        false,
        false);
  }

  private static Listing draft() {
    return new Listing(UUID.randomUUID(), profile("Lanka Pipes"), NOW);
  }

  private static Listing listed() {
    Listing listing = draft();
    listing.submit(NOW);
    assertThat(listing.approve(NOW)).isTrue();
    return listing;
  }

  private static String buyersSee(Listing listing) {
    return listing.checkedCompany().orElseThrow().name();
  }

  private static void refused(ThrowingCallable step) {
    assertThatThrownBy(step).isInstanceOf(DomainException.class);
  }

  @Test
  void approvalMakesADraftPublic() {
    Listing listing = draft();
    assertThat(listing.checkedCompany()).isEmpty();
    refused(() -> listing.approve(NOW));

    listing.submit(NOW);
    assertThat(listing.approve(NOW)).isTrue();

    assertThat(listing.status()).isEqualTo(ListingStatus.LISTED);
    assertThat(listing.verifiedAt()).isEqualTo(NOW);
    assertThat(listing.submittedAt()).isNull();
    refused(() -> listing.approve(NOW));
  }

  @Test
  void sentBackItIsADraftWithTheReason() {
    Listing listing = draft();
    listing.submit(NOW);

    assertThat(listing.sendBack("The website is not yours.")).isTrue();

    assertThat(listing.status()).isEqualTo(ListingStatus.DRAFT);
    assertThat(listing.staffMessage()).isEqualTo("The website is not yours.");
    listing.submit(NOW);
    assertThat(listing.staffMessage()).isNull();
  }

  @Test
  void buyersSeeTheCheckedNameUntilTheNewOneIsApproved() {
    Listing listing = listed();
    listing.edit(profile("Big Bank"), NOW);
    assertThat(listing.changesInReview()).isTrue();
    assertThat(buyersSee(listing)).isEqualTo("Lanka Pipes");

    assertThat(listing.approve(NOW)).isFalse();

    assertThat(buyersSee(listing)).isEqualTo("Big Bank");
    assertThat(listing.changesInReview()).isFalse();
    assertThat(listing.status()).isEqualTo(ListingStatus.LISTED);
  }

  @Test
  void anotherContactAddressWaitsForStaffToo() {
    Listing listing = listed();

    listing.edit(profile("Lanka Pipes", "thief@example.net"), NOW);

    assertThat(listing.changesInReview()).isTrue();
    assertThat(listing.checkedCompany().orElseThrow().contactEmail())
        .isEqualTo("sales@example.com");
    listing.sendBack("Not yours.");
    assertThat(listing.profile().contactEmail()).isEqualTo("sales@example.com");
  }

  @Test
  void refusedChangesGoBackToTheCheckedDetails() {
    Listing listing = listed();
    listing.edit(profile("Big Bank"), NOW);

    assertThat(listing.sendBack("You are not a bank.")).isFalse();

    assertThat(listing.status()).isEqualTo(ListingStatus.LISTED);
    assertThat(listing.profile().name()).isEqualTo("Lanka Pipes");
    assertThat(listing.changesInReview()).isFalse();
  }

  @Test
  void onlyLiftingEndsASuspension() {
    Listing listing = listed();
    listing.edit(profile("Big Bank"), NOW);
    listing.suspend("Reported by buyers.");

    assertThat(listing.status()).isEqualTo(ListingStatus.SUSPENDED);
    assertThat(listing.changesInReview()).isFalse();
    refused(listing::putBack);
    refused(listing::takeDown);
    refused(() -> listing.submit(NOW));
    refused(() -> listing.edit(profile("Other"), NOW));
    refused(() -> listing.approve(NOW));
    refused(() -> listing.suspend("Again"));

    listing.lift();
    assertThat(listing.status()).isEqualTo(ListingStatus.UNLISTED);
    assertThat(listing.profile().name()).isEqualTo("Lanka Pipes");
    listing.putBack();
    assertThat(listing.status()).isEqualTo(ListingStatus.LISTED);
  }

  @Test
  void aListingThatWasNeverPublicCannotBeSuspended() {
    refused(() -> draft().suspend("Why?"));
    refused(() -> draft().sendBack("Why?"));
    refused(() -> draft().lift());
  }
}
