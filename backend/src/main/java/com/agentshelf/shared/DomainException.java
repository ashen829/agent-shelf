package com.agentshelf.shared;

import org.jspecify.annotations.Nullable;

/**
 * A business rule rejected the request. Maps to HTTP 422.
 *
 * <p>The message is shown to the client, so never put secrets, stack details or raw untrusted input
 * in it.
 */
public class DomainException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final @Nullable String field;

  public DomainException(String message) {
    this(message, null);
  }

  /** A rule about one field: the response lists it, so a form can show the message under it. */
  public DomainException(String message, @Nullable String field) {
    super(message);
    this.field = field;
  }

  public @Nullable String field() {
    return field;
  }
}
