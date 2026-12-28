package com.agentshelf.marketplace.internal.persistence;

import com.agentshelf.marketplace.internal.domain.Listing;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Scoped by supplier: one row per supplier (index listing_supplier_uk). */
public interface ListingRepository extends JpaRepository<Listing, UUID> {

  Optional<Listing> findBySupplierId(UUID supplierId);
}
