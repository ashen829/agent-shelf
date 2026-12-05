package com.agentshelf.notifications;

/** An email could not be sent. */
public class EmailException extends RuntimeException {

  public EmailException(String message, Throwable cause) {
    super(message, cause);
  }
}
