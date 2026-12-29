package com.agentshelf.notifications.internal;

import com.agentshelf.identity.AdminEmailRequested;
import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailException;
import com.agentshelf.notifications.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends platform admins their invitation and login codes (ADR 0029), off the request thread. A
 * failure is logged without the link or code; asking again sends a new one.
 */
@Component
class AdminEmails {

  private static final Logger log = LoggerFactory.getLogger(AdminEmails.class);

  private final EmailSender sender;

  AdminEmails(EmailSender sender) {
    this.sender = sender;
  }

  @Async(NotificationsConfig.EXECUTOR)
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  void on(AdminEmailRequested request) {
    try {
      sender.send(compose(request));
    } catch (EmailException e) {
      log.error("Admin email ({}) could not be sent", request.kind(), e);
    }
  }

  static Email compose(AdminEmailRequested request) {
    return switch (request.kind()) {
      case INVITATION ->
          new Email(
              request.to(),
              "Your invitation to the AgentShelf staff console",
              """
              Hello,

              You are invited to help run AgentShelf. Open this link to choose a password:

              %s

              The link works once and expires in 3 days. If you didn't expect this, ignore it.
              """
                  .formatted(request.secret()));
      case LOGIN_CODE ->
          new Email(
              request.to(),
              "Your AgentShelf login code",
              """
              Hello,

              Your code for the AgentShelf staff console is:

              %s

              It works once and expires in 10 minutes. We never ask for it by phone or email. If
              you didn't just log in, someone knows your password: tell another admin now.
              """
                  .formatted(request.secret()));
    };
  }
}
