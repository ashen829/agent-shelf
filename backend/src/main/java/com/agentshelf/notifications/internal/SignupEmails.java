package com.agentshelf.notifications.internal;

import com.agentshelf.identity.SignupEmailRequested;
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
 * Sends the sign-up emails (ADR 0017): a link to finish signing up, or a note that the address
 * already has an account. Runs after the sign-up is committed, off the request thread, so a slow or
 * failing mail server never changes the form's answer. A failure is logged without the link; the
 * person can sign up again to get a new one.
 */
@Component
class SignupEmails {

  private static final Logger log = LoggerFactory.getLogger(SignupEmails.class);

  private final EmailSender sender;

  SignupEmails(EmailSender sender) {
    this.sender = sender;
  }

  @Async(NotificationsConfig.EXECUTOR)
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  void on(SignupEmailRequested request) {
    try {
      sender.send(compose(request));
    } catch (EmailException e) {
      log.error("Sign-up email ({}) could not be sent", request.kind(), e);
    }
  }

  static Email compose(SignupEmailRequested request) {
    return switch (request.kind()) {
      case VERIFY ->
          new Email(
              request.to(),
              "Finish signing up for AgentShelf",
              """
              Hello,

              Open this link to finish signing up for AgentShelf and create your account:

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

              If it wasn't you, you can ignore this email. Nothing about your account has changed.
              """
                  .formatted(request.link()));
    };
  }
}
