package com.agentshelf.marketplace;

import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.domain.ListingProfile;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import com.agentshelf.marketplace.internal.persistence.ListingRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
  private final boolean enabled;

  MarketplaceApi(
      ListingRepository listings,
      @Value("${agentshelf.marketplace.enabled:false}") boolean enabled) {
    this.listings = listings;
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
                profile.contactEmail(),
                profile.pricesVisible(),
                profile.stockVisible(),
                profile.locationsVisible()));
  }
}
