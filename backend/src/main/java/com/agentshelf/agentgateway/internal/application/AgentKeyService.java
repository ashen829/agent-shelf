package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.domain.AgentKeyRules;
import com.agentshelf.agentgateway.internal.domain.AgentKeys;
import com.agentshelf.agentgateway.internal.domain.AgentStatus;
import com.agentshelf.agentgateway.internal.domain.BuyerAgent;
import com.agentshelf.agentgateway.internal.persistence.BuyerAgentRepository;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in supplier's agent keys, and turning a key an agent presents into a principal. */
@Service
public class AgentKeyService {

  static final String NOT_FOUND = "Agent key not found.";

  private final BuyerAgentRepository agents;

  AgentKeyService(BuyerAgentRepository agents) {
    this.agents = agents;
  }

  /** Creates a key. The plain key is in the result and nowhere else, ever again. */
  @Transactional
  public CreatedKey create(CurrentUser user, String name) {
    String tidy = AgentKeyRules.validName(name);
    AgentKeyRules.checkRoomForAnother(
        agents.countBySupplierIdAndStatus(user.supplierId(), AgentStatus.ACTIVE));
    AgentKeys.NewKey key = AgentKeys.generate();
    BuyerAgent agent = agents.save(new BuyerAgent(user.supplierId(), tidy, key, Instant.now()));
    return new CreatedKey(agent, key.key());
  }

  @Transactional(readOnly = true)
  public Page<BuyerAgent> list(CurrentUser user, int page, int size) {
    return agents.findBySupplierIdOrderByCreatedAtDesc(
        user.supplierId(), PageRequest.of(page, size));
  }

  /** Revokes a key of this supplier. Revoking again is fine. */
  @Transactional
  public BuyerAgent revoke(CurrentUser user, UUID id) {
    BuyerAgent agent =
        agents
            .findByIdAndSupplierId(id, user.supplierId())
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    agent.revoke(Instant.now());
    return agent;
  }

  /** The agent a key belongs to, if the key is well formed, known and not revoked. */
  @Transactional(readOnly = true)
  public Optional<AgentPrincipal> authenticate(String key) {
    if (!AgentKeys.looksLikeKey(key)) {
      return Optional.empty();
    }
    return agents
        .findByKeyHash(AgentKeys.hash(key))
        .filter(a -> a.status() == AgentStatus.ACTIVE)
        .map(a -> new AgentPrincipal(a.id(), a.name(), Set.of(a.supplierId())));
  }
}
