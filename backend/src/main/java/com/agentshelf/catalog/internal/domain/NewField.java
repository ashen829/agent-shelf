package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.DomainException;

/** A file column that becomes a new field of the import's category (ADR 0024). */
public record NewField(int column, FieldDefinition definition) {

  public NewField {
    if (column < 0) {
      throw new DomainException("A column number can't be negative.");
    }
  }
}
