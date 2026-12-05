package com.agentshelf.agentgateway.internal.application;

/** The quote is unknown, malformed or not this agent's: all look the same. */
public class QuoteNotFoundException extends AgentNotFoundException {

  private static final long serialVersionUID = 1L;

  QuoteNotFoundException() {
    super("Quote not found.");
  }
}
