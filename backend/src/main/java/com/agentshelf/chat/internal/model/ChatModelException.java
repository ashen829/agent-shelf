package com.agentshelf.chat.internal.model;

/** The AI provider failed or took too long. What it cost is not known. */
public class ChatModelException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  public ChatModelException(String message, Throwable cause) {
    super(message, cause);
  }
}
