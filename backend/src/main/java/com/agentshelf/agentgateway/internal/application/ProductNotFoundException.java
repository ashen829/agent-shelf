package com.agentshelf.agentgateway.internal.application;

/** The product is unknown, archived, malformed or another supplier's: all look the same. */
public class ProductNotFoundException extends AgentNotFoundException {

  private static final long serialVersionUID = 1L;

  ProductNotFoundException() {
    super("Product not found.");
  }
}
