package com.agentshelf.notifications.internal;

import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Does not send anything: logs that an email would have gone out. For local work and tests. */
class LogEmailSender implements EmailSender {

  private static final Logger log = LoggerFactory.getLogger(LogEmailSender.class);

  @Override
  public void send(Email email) {
    log.info("Email not sent (AGENTSHELF_EMAIL=log): subject \"{}\"", email.subject());
  }
}
