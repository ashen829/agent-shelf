package com.agentshelf.marketplace.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.Role;
import com.agentshelf.identity.SupplierContacts;
import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.domain.ListingProfile;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import com.agentshelf.marketplace.internal.persistence.ListingRepository;
import com.agentshelf.media.MediaApi;
import com.agentshelf.media.SupplierLogo;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The signed-in supplier's listing. Anyone in the company can look at it; only the owner can change
 * what strangers see.
 */
@Service
public class ListingService {

  static final String CHANGED =
      "Someone else changed this listing. Reload the page to see their version, then try again.";

  private final ListingRepository listings;
  private final CatalogApi catalog;
  private final PriceCalculator calculator;
  private final MediaApi media;
  private final IdentityApi identity;
  private final boolean enabled;

  ListingService(
      ListingRepository listings,
      CatalogApi catalog,
      PriceCalculator calculator,
      MediaApi media,
      IdentityApi identity,
      @Value("${agentshelf.marketplace.enabled:false}") boolean enabled) {
    this.listings = listings;
    this.catalog = catalog;
    this.calculator = calculator;
    this.media = media;
    this.identity = identity;
    this.enabled = enabled;
  }

  /** The listing, or a suggestion made from the account when there is none yet. */
  @Transactional(readOnly = true)
  public ListingView get(CurrentUser user) {
    return listings
        .findBySupplierId(user.supplierId())
        .map(this::view)
        .orElseGet(() -> suggestion(user.supplierId()));
  }

  /**
   * Saves the profile. {@code version} is the one the supplier loaded, or null if it was never
   * saved.
   *
   * @throws DomainException if a value is invalid or the listing can't be changed now
   * @throws ConflictException if someone saved in between
   */
  @Transactional
  public ListingView save(CurrentUser user, @Nullable Long version, ListingProfile profile) {
    requireOwner(user);
    Optional<Listing> existing = listings.findBySupplierId(user.supplierId());
    Listing listing;
    if (existing.isPresent()) {
      listing = existing.get();
      requireVersion(listing, version);
      listing.edit(profile, Instant.now());
    } else if (version == null) {
      listing = new Listing(user.supplierId(), profile, Instant.now());
    } else {
      throw new ConflictException(CHANGED);
    }
    try {
      return view(listings.saveAndFlush(listing));
    } catch (DataIntegrityViolationException e) {
      if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("listing_supplier_uk")) {
        throw new ConflictException(CHANGED);
      }
      throw e;
    }
  }

  /**
   * Asks staff to check the listing.
   *
   * @throws DomainException if something is missing, there are no products, or it isn't a draft
   */
  @Transactional
  public ListingView submit(CurrentUser user, long version) {
    if (!catalog.hasActiveProducts(user.supplierId())) {
      throw new DomainException("Add at least one product before you ask to be listed.");
    }
    return change(user, version, l -> l.submit(Instant.now()));
  }

  @Transactional
  public ListingView withdraw(CurrentUser user, long version) {
    return change(user, version, Listing::withdraw);
  }

  @Transactional
  public ListingView takeDown(CurrentUser user, long version) {
    return change(user, version, Listing::takeDown);
  }

  @Transactional
  public ListingView putBack(CurrentUser user, long version) {
    return change(user, version, Listing::putBack);
  }

  /** Takes a new logo, shown beside the checked company name once it is processed. */
  @Transactional
  public SupplierLogo uploadLogo(CurrentUser user, byte[] content) {
    requireLogoEditable(user);
    return media.uploadLogo(user.supplierId(), content);
  }

  @Transactional
  public void removeLogo(CurrentUser user) {
    requireLogoEditable(user);
    media.removeLogo(user.supplierId());
  }

  private void requireLogoEditable(CurrentUser user) {
    requireOwner(user);
    listings.findBySupplierId(user.supplierId()).ifPresent(Listing::requireEditable);
  }

  private ListingView change(CurrentUser user, long version, Consumer<Listing> step) {
    requireOwner(user);
    Listing listing =
        listings
            .findBySupplierId(user.supplierId())
            .orElseThrow(() -> new DomainException("Save your listing first."));
    requireVersion(listing, version);
    step.accept(listing);
    return view(listings.saveAndFlush(listing));
  }

  private void requireOwner(CurrentUser user) {
    if (!enabled) {
      throw new DomainException("The marketplace is not open yet.");
    }
    if (user.role() != Role.OWNER) {
      throw new AccessDeniedException("Only the account owner can change the listing.");
    }
  }

  private static void requireVersion(Listing listing, @Nullable Long version) {
    if (version == null || listing.version() != version) {
      throw new ConflictException(CHANGED);
    }
  }

  private ListingView view(Listing listing) {
    return view(
        listing.supplierId(),
        listing.status(),
        listing.profile(),
        listing.changesInReview(),
        listing.submittedAt(),
        listing.verifiedAt(),
        listing.staffMessage(),
        listing.version());
  }

  private ListingView suggestion(UUID supplierId) {
    SupplierContacts contacts = identity.contactsOf(supplierId);
    ListingProfile profile =
        ListingProfile.suggested(
            contacts.supplierName(), contacts.emails().stream().findFirst().orElse(null));
    return view(supplierId, ListingStatus.DRAFT, profile, false, null, null, null, null);
  }

  private ListingView view(
      UUID supplierId,
      ListingStatus status,
      ListingProfile profile,
      boolean changesInReview,
      @Nullable Instant submittedAt,
      @Nullable Instant verifiedAt,
      @Nullable String staffMessage,
      @Nullable Long version) {
    return new ListingView(
        enabled,
        status,
        profile,
        changesInReview,
        submittedAt,
        verifiedAt,
        staffMessage,
        calculator.rules(supplierId).deliveryAreas(),
        catalog.hasActiveProducts(supplierId),
        catalog.marketplaceFields(supplierId),
        media.enabled(),
        media.logo(supplierId),
        version);
  }
}
