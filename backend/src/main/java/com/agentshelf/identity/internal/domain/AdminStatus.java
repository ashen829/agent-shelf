package com.agentshelf.identity.internal.domain;

/** Whether a platform admin can sign in. */
public enum AdminStatus {
  /** Got a link to choose a password. */
  INVITED,
  ACTIVE,
  /** Can't sign in, and open sessions stopped working. */
  DISABLED
}
