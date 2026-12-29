package com.agentshelf.marketplace.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.PublicProduct;
import com.agentshelf.identity.CurrentAdmin;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.ListingDecided;
import com.agentshelf.marketplace.ListingDecided.Decision;
import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.persistence.ListingRepository;
import com.agentshelf.media.MediaApi;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What platform admins do with listings (ADR 0029): the only code that works across suppliers. It
 * takes a {@link CurrentAdmin}, which only a signed-in admin's request can get, shows nothing that
 * wouldn't be public, and logs every decision.
 */
@Service
public class ListingReviewService {

  static final String CHANGED =
      "This listing changed since you opened it. Reload the page and look again.";

  private final ListingRepository listings;
  private final CatalogApi catalog;
  private final MediaApi media;
  private final IdentityApi identity;
  private final ApplicationEventPublisher events;

  ListingReviewService(
      ListingRepository listings,
      CatalogApi catalog,
      MediaApi media,
      IdentityApi identity,
      ApplicationEventPublisher events) {
    this.listings = listings;
    this.catalog = catalog;
    this.media = media;
    this.identity = identity;
    this.events = events;
  }

  /** Listings by filter and name; the ones waiting longest first. */
  @Transactional(readOnly = true)
  public Page<Listing> page(ReviewFilter filter, @Nullable String name, int page, int size) {
    String pattern =
        name == null || name.isBlank()
            ? "%"
            : "%"
                + name.strip().toLowerCase(java.util.Locale.ROOT).replaceAll("([%_!])", "!$1")
                + "%";
    return listings.review(
        filter == ReviewFilter.WAITING, filter.statuses(), pattern, PageRequest.of(page, size));
  }

  /** One listing with its logo, for the review page. */
  @Transactional(readOnly = true)
  public Reviewed get(UUID id) {
    return reviewed(find(id));
  }

  /** The products as buyers would see them, without prices, stock or places. */
  @Transactional(readOnly = true)
  public Page<ReviewedProduct> products(UUID id, int page, int size) {
    UUID supplierId = find(id).supplierId();
    Page<PublicProduct> found = catalog.publicProducts(supplierId, page, size);
    List<UUID> ids = found.map(PublicProduct::id).getContent();
    Map<UUID, String> thumbnails = media.thumbnails(supplierId, ids);
    return found.map(p -> new ReviewedProduct(p, thumbnails.get(p.id())));
  }

  @Transactional
  public Reviewed approve(CurrentAdmin admin, UUID id, long version) {
    return decide(
        admin,
        id,
        version,
        "LISTING_APPROVED",
        "Checked: registration, website, contact email and products.",
        listing -> listing.approve(Instant.now()) ? Decision.APPROVED : Decision.CHANGES_APPROVED);
  }

  @Transactional
  public Reviewed sendBack(CurrentAdmin admin, UUID id, long version, String reason) {
    return decide(
        admin,
        id,
        version,
        "LISTING_SENT_BACK",
        reason,
        listing -> listing.sendBack(reason) ? Decision.SENT_BACK : Decision.CHANGES_REFUSED);
  }

  @Transactional
  public Reviewed suspend(CurrentAdmin admin, UUID id, long version, String reason) {
    return decide(
        admin,
        id,
        version,
        "LISTING_SUSPENDED",
        reason,
        listing -> {
          listing.suspend(reason);
          return Decision.SUSPENDED;
        });
  }

  @Transactional
  public Reviewed lift(CurrentAdmin admin, UUID id, long version, String reason) {
    return decide(
        admin,
        id,
        version,
        "LISTING_SUSPENSION_LIFTED",
        reason,
        listing -> {
          listing.lift();
          return Decision.LIFTED;
        });
  }

  private Reviewed decide(
      CurrentAdmin admin,
      UUID id,
      long version,
      String action,
      String reason,
      Function<Listing, Decision> step) {
    Listing listing = find(id);
    // Staff decide about what they saw, not about what the supplier wrote a second ago.
    if (listing.version() != version) {
      throw new ConflictException(CHANGED);
    }
    String name = listing.profile().name();
    Decision decision = step.apply(listing);
    Listing saved = listings.saveAndFlush(listing);
    identity.logAdminAction(admin, action, id, name, reason);
    boolean told =
        decision != Decision.APPROVED
            && decision != Decision.CHANGES_APPROVED
            && decision != Decision.LIFTED;
    events.publishEvent(
        new ListingDecided(saved.supplierId(), decision, name, told ? reason : null));
    return reviewed(saved);
  }

  private Reviewed reviewed(Listing listing) {
    return new Reviewed(
        listing,
        media.logo(listing.supplierId()).url(),
        identity.contactsOf(listing.supplierId()).supplierName());
  }

  private Listing find(UUID id) {
    return listings.findById(id).orElseThrow(() -> new NotFoundException("Listing not found."));
  }

  /** A listing, its logo, and the name on the supplier's account. */
  public record Reviewed(Listing listing, @Nullable String logoUrl, String accountName) {}

  public record ReviewedProduct(PublicProduct product, @Nullable String thumbnailUrl) {}
}
