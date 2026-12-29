package com.agentshelf.marketplace.internal.persistence;

import com.agentshelf.marketplace.internal.domain.Listing;
import com.agentshelf.marketplace.internal.domain.ListingStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * One row per supplier. Suppliers only reach theirs, by supplier ID (index listing_supplier_uk);
 * the queries across suppliers are for platform admins.
 */
public interface ListingRepository extends JpaRepository<Listing, UUID> {

  Optional<Listing> findBySupplierId(UUID supplierId);

  /** Every supplier strangers can find (index listing_status_ix). */
  List<Listing> findByStatus(ListingStatus status);

  /** For staff: what waits for them first, longest wait on top; then by name. */
  @Query(
      "select l from Listing l where l.status in :statuses"
          + " and (:waiting = false or l.submittedAt is not null)"
          + " and (lower(l.name) like :pattern escape '!'"
          + " or lower(l.verifiedName) like :pattern escape '!')"
          + " order by l.submittedAt asc nulls last, l.name, l.id")
  Page<Listing> review(
      boolean waiting, Collection<ListingStatus> statuses, String pattern, Pageable page);
}
