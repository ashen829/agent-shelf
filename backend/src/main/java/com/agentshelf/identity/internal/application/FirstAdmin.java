package com.agentshelf.identity.internal.application;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/** At start-up, invites the admin named in {@code AGENTSHELF_ADMIN_EMAIL} while there is none. */
@Component
class FirstAdmin {

  private static final Logger log = LoggerFactory.getLogger(FirstAdmin.class);

  private final AdminAccounts accounts;
  private final String email;

  FirstAdmin(AdminAccounts accounts, @Value("${agentshelf.admin.email:}") String email) {
    this.accounts = accounts;
    this.email = email.strip();
  }

  @EventListener(ApplicationReadyEvent.class)
  void invite() {
    if (email.isEmpty()) {
      return;
    }
    try {
      accounts.inviteFirst(email, Instant.now());
    } catch (DataAccessException e) {
      // Another instance starting at the same moment was faster: one invitation is enough.
      log.info("The first platform admin was not invited by this instance");
    }
  }
}
