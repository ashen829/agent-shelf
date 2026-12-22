package com.agentshelf.catalog.internal.domain;

/** What a custom field holds (ADR 0020). */
public enum FieldType {
  TEXT(500),
  LONG_TEXT(5_000),
  NUMBER(0),
  YES_NO(0),
  DATE(0),
  CHOICE(0),
  MULTI_CHOICE(0);

  private final int maxLength;

  FieldType(int maxLength) {
    this.maxLength = maxLength;
  }

  /** Longest value in characters for text types, 0 for the others. */
  public int maxLength() {
    return maxLength;
  }

  public boolean hasChoices() {
    return this == CHOICE || this == MULTI_CHOICE;
  }
}
