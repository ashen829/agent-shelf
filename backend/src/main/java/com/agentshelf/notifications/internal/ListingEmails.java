package com.agentshelf.notifications.internal;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.ListingDecided;
import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailException;
import com.agentshelf.notifications.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tells a supplier's users what staff decided about their listing (ADR 0029). The Marketplace page
 * always shows the same, so an email that can't be sent is only logged.
 */
@Component
class ListingEmails {

  private static final Logger log = LoggerFactory.getLogger(ListingEmails.class);

  private final EmailSender sender;
  private final IdentityApi identity;
  private final String link;

  ListingEmails(
      EmailSender sender, IdentityApi identity, @Value("${agentshelf.app-url}") String appUrl) {
    this.sender = sender;
    this.identity = identity;
    this.link = appUrl.replaceAll("/+$", "") + "/marketplace";
  }

  @Async(NotificationsConfig.EXECUTOR)
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  void on(ListingDecided decided) {
    for (String to : identity.contactsOf(decided.supplierId()).emails()) {
      try {
        sender.send(compose(to, decided, link));
      } catch (EmailException e) {
        log.error("Listing email ({}) could not be sent", decided.decision(), e);
      }
    }
  }

  static Email compose(String to, ListingDecided decided, String link) {
    String subject =
        switch (decided.decision()) {
          case APPROVED -> "Your listing is public";
          case CHANGES_APPROVED -> "Your new company details are public";
          case SENT_BACK -> "Your listing needs a change";
          case CHANGES_REFUSED -> "Your new company details were not accepted";
          case SUSPENDED -> "Your listing is suspended";
          case LIFTED -> "Your listing is no longer suspended";
        };
    String what =
        switch (decided.decision()) {
          case APPROVED ->
              "We checked %s. Buyers and their AI assistants can now find your products.";
          case CHANGES_APPROVED ->
              "We checked the new company details of %s. Buyers see them from now on.";
          case SENT_BACK ->
              "We checked the listing of %s and can't make it public yet. You can change it and"
                  + " send it again.";
          case CHANGES_REFUSED ->
              "We checked the new company details of %s and can't accept them. Buyers keep seeing"
                  + " the old ones.";
          case SUSPENDED ->
              "We took the listing of %s down. Buyers can't find it. Your own agent keys keep"
                  + " working.";
          case LIFTED -> "The listing of %s is no longer suspended. You can put it back.";
        };
    String message = decided.message();
    StringBuilder body = new StringBuilder("Hello,\n\n");
    body.append(what.formatted(decided.companyName())).append("\n\n");
    if (message != null) {
      body.append("Our message:\n").append(message).append("\n\n");
    }
    body.append("Your listing: ").append(link).append('\n');
    return new Email(to, subject, body.toString());
  }
}
