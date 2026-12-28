package com.agentshelf.identity.internal.domain;

/** Whether a buyer can sign in and use connected assistants. */
public enum BuyerStatus {
  ACTIVE,
  /** Stopped by staff. */
  SUSPENDED
}
