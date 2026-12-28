package com.agentshelf.notifications.internal;

import com.agentshelf.identity.AccountEmailRequested;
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
 * Sends the sign-up and password emails (ADR 0017, 0030). Runs after the change is committed, off
 * the request thread, so a slow or failing mail server never changes the form's answer. A failure
 * is logged without the link; the person can ask again to get a new one.
 */
@Component
class AccountEmails {

  private static final Logger log = LoggerFactory.getLogger(AccountEmails.class);

  private final EmailSender sender;

  AccountEmails(EmailSender sender) {
    this.sender = sender;
  }

  @Async(NotificationsConfig.EXECUTOR)
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  void on(AccountEmailRequested request) {
    try {
      sender.send(compose(request));
    } catch (EmailException e) {
      log.error("Account email ({}) could not be sent", request.kind(), e);
    }
  }

  static Email compose(AccountEmailRequested request) {
    return switch (request.kind()) {
      case VERIFY ->
          new Email(
              request.to(),
              "Finish signing up for AgentShelf",
              """
              Hello,

              Open this link to choose a password and create your AgentShelf account:

              %s

              The link works once and expires in 24 hours.

              If you didn't sign up, ignore this email. No account is created without the link.
              """
                  .formatted(request.link()));
      case ALREADY_REGISTERED ->
          new Email(
              request.to(),
              "You already have an AgentShelf account",
              """
              Hello,

              Someone tried to sign up for AgentShelf with this email address, but it already has
              an account. If it was you, log in here:

              %s

              Forgot your password? You can choose a new one from that page.

              If it wasn't you, you can ignore this email. Nothing about your account has changed.
              """
                  .formatted(request.link()));
      case RESET_PASSWORD ->
          new Email(
              request.to(),
              "Choose a new AgentShelf password",
              """
              Hello,

              Open this link to choose a new password for AgentShelf:

              %s

              The link works once and expires in 1 hour.

              If you didn't ask for this, ignore this email. Your password stays the same.
              """
                  .formatted(request.link()));
      case PASSWORD_CHANGED ->
          new Email(
              request.to(),
              "Your AgentShelf password was changed",
              """
              Hello,

              The password of your AgentShelf account was just changed, and the account was signed
              out everywhere.

              If this wasn't you, somebody can read your email. Secure your mailbox first, then
              choose a new password here:

              %s
              """
                  .formatted(request.link()));
    };
  }
}
