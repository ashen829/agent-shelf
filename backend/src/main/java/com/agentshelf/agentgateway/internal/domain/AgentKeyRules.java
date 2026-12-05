package com.agentshelf.agentgateway.internal.domain;

import com.agentshelf.shared.DomainException;

/** What a supplier may do with agent keys. */
public final class AgentKeyRules {

  public static final int MAX_NAME = 60;

  /** Active keys per supplier. Revoke one to make room. */
  public static final int MAX_ACTIVE_KEYS = 20;

  private AgentKeyRules() {}

  /** The name without surrounding spaces and with inner runs of spaces collapsed. */
  public static String validName(String name) {
    String tidy = name.strip().replaceAll("\\s+", " ");
    if (tidy.isEmpty() || tidy.length() > MAX_NAME) {
      throw new DomainException("The name must be 1 to " + MAX_NAME + " characters.");
    }
    if (tidy.codePoints().anyMatch(Character::isISOControl)) {
      throw new DomainException("The name can't contain control characters.");
    }
    return tidy;
  }

  public static void checkRoomForAnother(long activeKeys) {
    if (activeKeys >= MAX_ACTIVE_KEYS) {
      throw new DomainException(
          "You can have at most " + MAX_ACTIVE_KEYS + " active agent keys. Revoke one first.");
    }
  }
}
