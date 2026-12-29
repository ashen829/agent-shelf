package com.agentshelf.notifications;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An email could not be sent. The mail server's own words often repeat the address, so they are
 * left out: only the kinds of the errors are kept, which is enough to tell a refused login from a
 * server that is down.
 */
public class EmailException extends RuntimeException {

  public EmailException(String message, Throwable cause) {
    super(message + " (" + kinds(cause) + ")");
  }

  private static String kinds(Throwable cause) {
    return Stream.iterate(cause, Objects::nonNull, Throwable::getCause)
        .limit(5)
        .map(e -> e.getClass().getSimpleName())
        .collect(Collectors.joining(", "));
  }
}
