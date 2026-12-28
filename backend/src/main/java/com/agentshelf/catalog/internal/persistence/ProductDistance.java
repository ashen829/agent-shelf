package com.agentshelf.catalog.internal.persistence;

import java.util.UUID;

/** How far one product is from a place. */
public interface ProductDistance {
  UUID getId();

  double getMetres();
}
