package com.agentshelf.shared;

/**
 * The caller did something too often and must wait. Maps to HTTP 429 with a {@code Retry-After}
 * header. The message is shown to the client.
 */
public class TooManyRequestsException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final long retryAfterSeconds;

  public TooManyRequestsException(String message, long retryAfterSeconds) {
    super(message);
    this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
  }

  /** Whole seconds until the caller may try again, at least 1. */
  public long retryAfterSeconds() {
    return retryAfterSeconds;
  }
}
