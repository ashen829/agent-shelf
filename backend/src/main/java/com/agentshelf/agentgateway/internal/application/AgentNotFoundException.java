package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.shared.DomainException;

/**
 * The product or quote asked for is unknown, archived, malformed, or not the agent's to read: all
 * look the same, so an agent learns nothing about IDs it doesn't own.
 */
public abstract class AgentNotFoundException extends DomainException {

  private static final long serialVersionUID = 1L;

  AgentNotFoundException(String message) {
    super(message);
  }
}
