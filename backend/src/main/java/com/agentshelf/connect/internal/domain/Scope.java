package com.agentshelf.connect.internal.domain;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** What a buyer can allow an assistant to do. */
public enum Scope {
  CATALOG_READ("catalog.read"),
  QUOTES_WRITE("quotes.write");

  private final String value;

  Scope(String value) {
    this.value = value;
  }

  public String value() {
    return value;
  }

  public static Set<String> all() {
    return Arrays.stream(values()).map(Scope::value).collect(Collectors.toUnmodifiableSet());
  }
}
