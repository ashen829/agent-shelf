package com.agentshelf.agentgateway.internal.security;

import com.agentshelf.identity.CurrentBuyer;
import java.util.Set;
import java.util.UUID;

/** Who is calling the MCP server. What they may read follows from the kind of caller. */
public sealed interface AgentPrincipal {

  /** The agent key or the connection, for the log. */
  UUID agentId();

  String name();

  /** Whose calls are counted together against the limits (ADR 0010). */
  UUID limitedAs();

  /** An agent with a key that one supplier made: it opens that supplier's catalog (ADR 0009). */
  record SupplierKey(UUID agentId, String name, UUID supplierId) implements AgentPrincipal {

    @Override
    public UUID limitedAs() {
      return agentId;
    }
  }

  /**
   * An assistant a buyer connected with OAuth: it opens every listed supplier (ADR 0027, 0028).
   * {@code agentId} is the connection; {@code scopes} is what the buyer allowed.
   */
  record BuyerAssistant(UUID agentId, String name, CurrentBuyer buyer, Set<String> scopes)
      implements AgentPrincipal {

    public BuyerAssistant {
      scopes = Set.copyOf(scopes);
    }

    /** All of a buyer's assistants share one limit, so connecting again doesn't raise it. */
    @Override
    public UUID limitedAs() {
      return buyer.buyerId();
    }
  }
}
