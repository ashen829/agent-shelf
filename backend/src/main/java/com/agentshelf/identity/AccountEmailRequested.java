package com.agentshelf.identity;

/**
 * Someone signs up or resets a password: send them an email. Published after the change is stored
 * and handled once the transaction commits. The link is only in this event (in memory), never
 * stored.
 *
 * @param to the address of the account, or the one typed into the sign-up form (normalized)
 * @param kind what the email says
 * @param link where the email leads to
 */
public record AccountEmailRequested(String to, Kind kind, String link) {

  public enum Kind {
    /** A link to finish signing up. */
    VERIFY,
    /** Somebody signed up with an address that has an account. */
    ALREADY_REGISTERED,
    /** A link to choose a new password. */
    RESET_PASSWORD,
    /** The password was changed: a warning in case it was somebody else. */
    PASSWORD_CHANGED
  }

  @Override
  public String toString() {
    return "AccountEmailRequested[kind=" + kind + "]";
  }
}
