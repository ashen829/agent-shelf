package com.agentshelf.marketplace;

import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.marketplace.internal.application.ReportService;
import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.domain.ListingProfile;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import com.agentshelf.marketplace.internal.persistence.ListingRepository;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the marketplace module: which suppliers strangers can find now. Read on every call,
 * so taking a listing down or suspending it works at once. Empty while the marketplace is off.
 */
@Component
public class MarketplaceApi {

  private final ListingRepository listings;
  private final ReportService reports;
  private final boolean enabled;

  MarketplaceApi(
      ListingRepository listings,
      ReportService reports,
      @Value("${agentshelf.marketplace.enabled:false}") boolean enabled) {
    this.listings = listings;
    this.reports = reports;
    this.enabled = enabled;
  }

  @Transactional(readOnly = true)
  public List<ListedSupplier> listed() {
    return enabled
        ? listings.findByStatus(ListingStatus.LISTED).stream()
            .flatMap(l -> view(l).stream())
            .toList()
        : List.of();
  }

  @Transactional(readOnly = true)
  public Optional<ListedSupplier> listed(UUID supplierId) {
    return enabled
        ? listings
            .findBySupplierId(supplierId)
            .filter(l -> l.status() == ListingStatus.LISTED)
            .flatMap(MarketplaceApi::view)
        : Optional.empty();
  }

  /**
   * A supplier that a buyer dealt with before, whether or not it is public now. A suspended one
   * comes without its contact address, so staff's decision also stops new contacts.
   */
  @Transactional(readOnly = true)
  public Optional<ListedSupplier> onceListed(UUID supplierId) {
    return listings
        .findBySupplierId(supplierId)
        .flatMap(
            l -> view(l).map(s -> l.status() == ListingStatus.SUSPENDED ? s.withoutContact() : s));
  }

  /** Whether staff suspended this supplier: it then can't be in touch with buyers. */
  @Transactional(readOnly = true)
  public boolean isSuspended(UUID supplierId) {
    return listings
        .findBySupplierId(supplierId)
        .filter(l -> l.status() == ListingStatus.SUSPENDED)
        .isPresent();
  }

  /**
   * Tells staff about a public supplier or one of its products. It changes nothing by itself.
   *
   * @throws com.agentshelf.shared.NotFoundException if there is no such public supplier or product
   * @throws com.agentshelf.shared.DomainException if the details are not acceptable, or the buyer
   *     sent too many (the message is safe to show)
   */
  public void report(
      CurrentBuyer buyer,
      UUID supplierId,
      @Nullable UUID productId,
      ReportReason reason,
      @Nullable String details) {
    if (!enabled) {
      throw new NotFoundException("Supplier not found.");
    }
    reports.add(buyer, supplierId, productId, reason, details, Instant.now());
  }

  private static Optional<ListedSupplier> view(Listing listing) {
    ListingProfile profile = listing.profile();
    return listing
        .checkedCompany()
        .map(company ->
            new ListedSupplier(
                listing.supplierId(),
                company.name(),
                company.website(),
                profile.summary(),
                profile.city(),
                profile.country(),
                company.contactEmail(),
                profile.pricesVisible(),
                profile.stockVisible(),
                profile.locationsVisible(),
                profile.visitorsAllowed(),
                profile.visitorsSeePrices()));
  }
}
