package com.agentshelf.notifications;

/** Port for sending email. Adapters: log only, or SMTP. */
public interface EmailSender {

  /**
   * Sends the email.
   *
   * @throws EmailException if it could not be sent; the caller may try again later
   */
  void send(Email email);
}
