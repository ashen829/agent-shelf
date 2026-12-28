package com.agentshelf.identity;

/**
 * An email to a platform admin (ADR 0029). The secret in it is only in this event (in memory).
 *
 * @param to the admin's address
 * @param kind an invitation, or the code for the second step of signing in
 * @param secret the invitation's link, or the 6-digit code
 */
public record AdminEmailRequested(String to, Kind kind, String secret) {

  public enum Kind {
    INVITATION,
    LOGIN_CODE
  }

  @Override
  public String toString() {
    return "AdminEmailRequested[kind=" + kind + "]";
  }
}
