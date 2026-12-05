package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.shared.DomainException;

/** The product is unknown, archived, malformed or another supplier's: all look the same. */
public class ProductNotFoundException extends DomainException {

  private static final long serialVersionUID = 1L;

  ProductNotFoundException() {
    super("Product not found.");
  }
}
