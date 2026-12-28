package com.agentshelf.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.identity.AdminEmailRequested;
import com.agentshelf.marketplace.ListingDecided;
import com.agentshelf.marketplace.ListingDecided.Decision;
import com.agentshelf.notifications.Email;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class StaffEmailsTest {

  @Test
  void anAdminGetsTheLinkOrTheCodeAndItNeverShowsInLogs() {
    AdminEmailRequested code =
        new AdminEmailRequested("a@example.com", AdminEmailRequested.Kind.LOGIN_CODE, "012345");
    AdminEmailRequested invite =
        new AdminEmailRequested(
            "a@example.com",
            AdminEmailRequested.Kind.INVITATION,
            "https://app.example/admin/accept-invite#tok");

    assertThat(AdminEmails.compose(code).body()).contains("012345");
    assertThat(AdminEmails.compose(code).subject()).doesNotContain("012345");
    assertThat(AdminEmails.compose(invite).body()).contains(invite.secret());
    assertThat(code.toString() + invite).doesNotContain("012345", "tok", "a@example.com");
  }

  @ParameterizedTest
  @EnumSource(Decision.class)
  void everyDecisionNamesTheCompanyAndLinksToTheListing(Decision decision) {
    Email email =
        ListingEmails.compose(
            "owner@example.com",
            new ListingDecided(UUID.randomUUID(), decision, "100% Pipes", "Because."),
            "https://app.example/marketplace");

    assertThat(email.subject()).isNotBlank();
    assertThat(email.body())
        .contains("100% Pipes", "Our message:\nBecause.", "https://app.example/marketplace");
  }
}
