package com.agentshelf.identity.internal.persistence;

import com.agentshelf.identity.internal.domain.Buyer;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Buyers belong to no supplier: this is not tenant data. */
public interface BuyerRepository extends JpaRepository<Buyer, UUID> {

  Optional<Buyer> findByEmail(String normalizedEmail);

  boolean existsByEmail(String normalizedEmail);
}
