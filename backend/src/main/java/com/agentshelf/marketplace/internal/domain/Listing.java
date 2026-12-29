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
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One supplier's place in the marketplace. The company name, website, registration number and
 * contact address are kept twice: as last written, and as last checked by staff. Buyers only ever
 * see the checked ones, so a listed supplier can't turn into another company without a new check
 * (ADR 0029).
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
  private @Nullable String verifiedContactEmail;
  private @Nullable Instant verifiedAt;
  private @Nullable String summary;
  private @Nullable String city;
  private @Nullable String country;
  private @Nullable String contactEmail;
  private boolean pricesVisible;
  private boolean stockVisible;
  private boolean locationsVisible;
  private boolean visitorsAllowed;
  private boolean visitorsSeePrices;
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
    visitorsAllowed = profile.visitorsAllowed();
    visitorsSeePrices = profile.visitorsSeePrices();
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

  /**
   * Staff checked the company: what is written now is what buyers see.
   *
   * @return true for a first check, which makes the listing public; false for changed details
   */
  public boolean approve(Instant now) {
    boolean first = requireWaiting();
    verifiedName = name;
    verifiedWebsite = website;
    verifiedRegistration = registrationNumber;
    verifiedContactEmail = contactEmail;
    verifiedAt = now;
    submittedAt = null;
    staffMessage = null;
    if (first) {
      status = ListingStatus.LISTED;
    }
    return first;
  }

  /**
   * Staff don't accept it. A first review goes back to a draft; changed details go back to the
   * checked ones, which buyers saw all along.
   *
   * @return true for a first review
   */
  public boolean sendBack(String reason) {
    boolean first = requireWaiting();
    if (first) {
      status = ListingStatus.DRAFT;
    } else {
      restoreChecked();
    }
    submittedAt = null;
    staffMessage = reason;
    return first;
  }

  /** Staff take a checked listing down. Only {@link #lift} ends it. */
  public void suspend(String reason) {
    if (!isChecked()) {
      throw new DomainException("Only a listing that was public can be suspended.");
    }
    restoreChecked();
    status = ListingStatus.SUSPENDED;
    submittedAt = null;
    staffMessage = reason;
  }

  /** Ends a suspension. The supplier decides when to be public again. */
  public void lift() {
    requireStatus(ListingStatus.SUSPENDED, "This listing is not suspended.");
    status = ListingStatus.UNLISTED;
    staffMessage = null;
  }

  /** True for a first review, false for changed details. */
  private boolean requireWaiting() {
    if (status == ListingStatus.IN_REVIEW) {
      return true;
    }
    if (changesInReview()) {
      return false;
    }
    throw new DomainException("Nothing in this listing waits for a check.");
  }

  private void restoreChecked() {
    name = Objects.requireNonNull(verifiedName, "A checked listing has a checked name");
    website = verifiedWebsite;
    registrationNumber = verifiedRegistration;
    contactEmail = verifiedContactEmail;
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
        && Objects.equals(registrationNumber, verifiedRegistration)
        && Objects.equals(contactEmail, verifiedContactEmail);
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
        locationsVisible,
        visitorsAllowed,
        visitorsSeePrices);
  }

  /** True while changed company details of a checked listing wait for staff. */
  public boolean changesInReview() {
    return isChecked() && submittedAt != null;
  }

  public @Nullable Instant submittedAt() {
    return submittedAt;
  }

  /** The company as staff last checked it, which is what buyers see; empty before that. */
  public Optional<CheckedCompany> checkedCompany() {
    return verifiedName == null
        ? Optional.empty()
        : Optional.of(
            new CheckedCompany(
                verifiedName, verifiedWebsite, verifiedRegistration, verifiedContactEmail));
  }

  /** Company details that staff checked. */
  public record CheckedCompany(
      String name,
      @Nullable String website,
      @Nullable String registrationNumber,
      @Nullable String contactEmail) {}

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
