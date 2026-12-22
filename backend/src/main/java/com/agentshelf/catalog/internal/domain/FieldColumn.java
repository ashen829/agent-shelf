package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.DomainException;

/** One file column that fills one custom field, by field key (ADR 0024). */
public record FieldColumn(int column, String key) {

  public FieldColumn {
    if (column < 0) {
      throw new DomainException("A column number can't be negative.");
    }
    if (!FieldDefinition.KEY.matcher(key).matches()) {
      throw new DomainException("A field key is not valid.");
    }
  }
}
