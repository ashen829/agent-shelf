package com.agentshelf.agentgateway.internal.security;

import java.util.Set;
import java.util.UUID;

/**
 * Who is calling the MCP server: a buyer agent, and the suppliers whose catalogs it may read. Today
 * a key opens exactly one supplier. Tools ask the principal for the supplier and never assume it,
 * so a shared marketplace connector (one buyer, many suppliers) only needs another way to build a
 * principal.
 */
public record AgentPrincipal(UUID agentId, String name, Set<UUID> supplierIds) {

  public AgentPrincipal {
    supplierIds = Set.copyOf(supplierIds);
  }

  /**
   * The one supplier this agent reads. Fails if there are several: searching across suppliers is
   * not built yet, and must not silently pick one.
   */
  public UUID onlySupplier() {
    if (supplierIds.size() != 1) {
      throw new IllegalStateException(
          "Agent " + agentId + " has " + supplierIds.size() + " suppliers");
    }
    return supplierIds.iterator().next();
  }
}
