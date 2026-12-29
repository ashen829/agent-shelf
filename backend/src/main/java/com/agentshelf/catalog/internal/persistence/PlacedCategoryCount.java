package com.agentshelf.catalog.internal.persistence;

/** A category name with how many active products are in it or directly under it. */
public interface PlacedCategoryCount {
  String getName();

  long getCount();
}
