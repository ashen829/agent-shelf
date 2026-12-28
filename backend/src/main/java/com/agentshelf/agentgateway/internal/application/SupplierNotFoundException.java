package com.agentshelf.agentgateway.internal.application;

/** The supplier is unknown, malformed or not listed (any more): all look the same. */
public class SupplierNotFoundException extends AgentNotFoundException {

  private static final long serialVersionUID = 1L;

  SupplierNotFoundException() {
    super("Supplier not found.");
  }
}
