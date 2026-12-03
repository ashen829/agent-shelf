package com.agentshelf.catalog.internal.persistence;

import java.util.UUID;

/** One row of the similar-names query. */
public interface SimilarNamePair {
  UUID getFirstId();

  UUID getSecondId();

  double getSimilarity();
}
