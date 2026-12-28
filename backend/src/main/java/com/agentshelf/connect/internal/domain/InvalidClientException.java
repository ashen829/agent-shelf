package com.agentshelf.connect.internal.domain;

import java.io.Serial;

/** A client that must not be used, because of its address or what its document says. */
public class InvalidClientException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  public InvalidClientException(String message) {
    super(message);
  }
}
