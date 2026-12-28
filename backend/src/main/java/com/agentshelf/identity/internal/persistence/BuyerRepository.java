package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.BuyerStatus;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Buyers belong to no supplier: this is not tenant data. */
public interface BuyerRepository extends JpaRepository<Buyer, UUID> {

  Optional<Buyer> findByEmail(String normalizedEmail);

  boolean existsByEmail(String normalizedEmail);

  /** For staff, newest first. Indexes buyer_search_trgm_ix and buyer_created_ix. */
  @Query(
      "select b from Buyer b where b.status in :statuses"
          + " and (lower(b.companyName) like :pattern escape '!' or b.email like :pattern escape '!')"
          + " order by b.createdAt desc, b.id")
  Page<Buyer> search(Collection<BuyerStatus> statuses, String pattern, Pageable page);
}
