package com.agentshelf.agentgateway.internal.persistence;

import com.agentshelf.agentgateway.internal.domain.AgentStatus;
import com.agentshelf.agentgateway.internal.domain.BuyerAgent;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every dashboard query is scoped by supplier. Calls from agents look up by key hash. */
public interface BuyerAgentRepository extends JpaRepository<BuyerAgent, UUID> {

  /** Index buyer_agent_key_hash_uk. */
  Optional<BuyerAgent> findByKeyHash(String keyHash);

  /** Index buyer_agent_supplier_ix. */
  Page<BuyerAgent> findBySupplierIdOrderByCreatedAtDesc(UUID supplierId, Pageable pageable);

  Optional<BuyerAgent> findByIdAndSupplierId(UUID id, UUID supplierId);

  long countBySupplierIdAndStatus(UUID supplierId, AgentStatus status);
}
