package com.agentshelf.marketplace.internal.domain;

import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One supplier's place in the marketplace. The company name, website and registration number are
 * kept twice: as last written, and as last checked by staff. Buyers only ever see the checked ones,
 * so a listed supplier can't turn into another company without a new check (ADR 0029).
 */
@Entity
@Table(schema = "marketplace", name = "listing")
public class Listing {

  @Id private UUID id;
  private UUID supplierId;

  @Enumerated(EnumType.STRING)
  private ListingStatus status;

  private String name;
  private @Nullable String website;
  private @Nullable String registrationNumber;
  private @Nullable String verifiedName;
  private @Nullable String verifiedWebsite;
  private @Nullable String verifiedRegistration;
  private @Nullable Instant verifiedAt;
  private @Nullable String summary;
  private @Nullable String city;
  private @Nullable String country;
  private @Nullable String contactEmail;
  private boolean pricesVisible;
  private boolean stockVisible;
  private boolean locationsVisible;
  private @Nullable Instant submittedAt;
  private @Nullable String staffMessage;
  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected Listing() {}

  public Listing(UUID supplierId, ListingProfile profile, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.status = ListingStatus.DRAFT;
    this.createdAt = now;
    this.updatedAt = now;
    write(profile);
  }

  /**
   * Saves what the supplier wrote. On a checked listing, changed company details wait for staff
   * while the rest is public at once.
   *
   * @throws DomainException if staff are checking or have suspended the listing, or a checked one
   *     would become incomplete
   */
  public void edit(ListingProfile profile, Instant now) {
    requireEditable();
    if (isChecked()) {
      profile.requireComplete();
    }
    write(profile);
    if (isChecked()) {
      submittedAt = sameCompanyAsChecked() ? null : Objects.requireNonNullElse(submittedAt, now);
      staffMessage = null;
    }
  }

  /** Staff check what they see: nothing changes under their hands, or after a suspension. */
  public void requireEditable() {
    if (status == ListingStatus.IN_REVIEW) {
      throw new DomainException(
          "We are checking this listing. Withdraw it from review to change it.");
    }
    if (status == ListingStatus.SUSPENDED) {
      throw new DomainException("This listing is suspended. Contact us to change it.");
    }
  }

  private void write(ListingProfile profile) {
    name = profile.name();
    website = profile.website();
    registrationNumber = profile.registrationNumber();
    summary = profile.summary();
    city = profile.city();
    country = profile.country();
    contactEmail = profile.contactEmail();
    pricesVisible = profile.pricesVisible();
    stockVisible = profile.stockVisible();
    locationsVisible = profile.locationsVisible();
  }

  /** Asks staff to check a draft. */
  public void submit(Instant now) {
    requireStatus(ListingStatus.DRAFT, "Only a draft can be sent for review.");
    profile().requireComplete();
    status = ListingStatus.IN_REVIEW;
    submittedAt = now;
    staffMessage = null;
  }

  /** Takes a draft back before staff have decided. */
  public void withdraw() {
    requireStatus(ListingStatus.IN_REVIEW, "This listing is not in review.");
    status = ListingStatus.DRAFT;
    submittedAt = null;
  }

  /** Takes a public listing down. Buyers stop finding it at once. */
  public void takeDown() {
    requireStatus(ListingStatus.LISTED, "This listing is not public.");
    status = ListingStatus.UNLISTED;
  }

  /** Makes a checked listing public again. */
  public void putBack() {
    requireStatus(ListingStatus.UNLISTED, "Only a listing you took down can be put back.");
    status = ListingStatus.LISTED;
  }

  private void requireStatus(ListingStatus expected, String otherwise) {
    if (status != expected) {
      throw new DomainException(otherwise);
    }
  }

  private boolean isChecked() {
    return status == ListingStatus.LISTED || status == ListingStatus.UNLISTED;
  }

  private boolean sameCompanyAsChecked() {
    return name.equals(verifiedName)
        && Objects.equals(website, verifiedWebsite)
        && Objects.equals(registrationNumber, verifiedRegistration);
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public ListingStatus status() {
    return status;
  }

  /** What the supplier wrote last. */
  public ListingProfile profile() {
    return new ListingProfile(
        name,
        website,
        registrationNumber,
        summary,
        city,
        country,
        contactEmail,
        pricesVisible,
        stockVisible,
        locationsVisible);
  }

  /** True while changed company details of a checked listing wait for staff. */
  public boolean changesInReview() {
    return isChecked() && submittedAt != null;
  }

  public @Nullable Instant submittedAt() {
    return submittedAt;
  }

  public @Nullable Instant verifiedAt() {
    return verifiedAt;
  }

  public @Nullable String staffMessage() {
    return staffMessage;
  }

  public long version() {
    Long v = version;
    return v == null ? 0 : v;
  }
}
