package com.agentshelf.identity;

/**
 * Someone used the sign-up form: send them an email. Published after the sign-up is stored and
 * handled once the transaction commits. The link is only in this event (in memory), never stored.
 *
 * @param to the address typed into the form (normalized)
 * @param kind a link to finish signing up, or a note that the address already has an account
 * @param link where the email's button goes (the verify link, or the login page)
 */
public record SignupEmailRequested(String to, Kind kind, String link) {

  public enum Kind {
    VERIFY,
    ALREADY_REGISTERED
  }

  @Override
  public String toString() {
    return "SignupEmailRequested[kind=" + kind + "]";
  }
}
