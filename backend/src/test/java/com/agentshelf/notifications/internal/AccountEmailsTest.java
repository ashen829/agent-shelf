package com.agentshelf.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.identity.AccountEmailRequested;
import com.agentshelf.identity.AccountEmailRequested.Kind;
import com.agentshelf.notifications.Email;
import org.junit.jupiter.api.Test;

class AccountEmailsTest {

  @Test
  void theVerifyEmailCarriesTheLinkAndSaysWhatToDoIfItWasNotYou() {
    Email email =
        AccountEmails.compose(
            new AccountEmailRequested(
                "a@example.com", Kind.VERIFY, "https://app.example/verify-email#abc"));

    assertThat(email.to()).isEqualTo("a@example.com");
    assertThat(email.subject()).isEqualTo("Finish signing up for AgentShelf");
    assertThat(email.body())
        .contains("https://app.example/verify-email#abc")
        .contains("expires in 24 hours")
        .contains("If you didn't sign up, ignore this email");
  }

  @Test
  void aRegisteredAddressIsToldToLogIn() {
    Email email =
        AccountEmails.compose(
            new AccountEmailRequested(
                "a@example.com", Kind.ALREADY_REGISTERED, "https://app.example/login"));

    assertThat(email.subject()).isEqualTo("You already have an AgentShelf account");
    assertThat(email.body())
        .contains("https://app.example/login")
        .doesNotContain("#")
        .contains("Forgot your password?");
  }

  @Test
  void theResetEmailCarriesTheLinkAndSaysThatNothingChangedYet() {
    Email email =
        AccountEmails.compose(
            new AccountEmailRequested(
                "a@example.com", Kind.RESET_PASSWORD, "https://app.example/reset-password#abc"));

    assertThat(email.subject()).isEqualTo("Choose a new AgentShelf password");
    assertThat(email.body())
        .contains("https://app.example/reset-password#abc")
        .contains("expires in 1 hour")
        .contains("Your password stays the same");
  }

  @Test
  void aChangedPasswordIsReportedWithAWayBack() {
    Email email =
        AccountEmails.compose(
            new AccountEmailRequested(
                "a@example.com", Kind.PASSWORD_CHANGED, "https://app.example/forgot-password"));

    assertThat(email.subject()).isEqualTo("Your AgentShelf password was changed");
    assertThat(email.body())
        .contains("If this wasn't you")
        .contains("https://app.example/forgot-password");
  }

  @Test
  void theEventNeverPrintsTheLink() {
    assertThat(new AccountEmailRequested("a@example.com", Kind.VERIFY, "secret-link").toString())
        .doesNotContain("secret-link")
        .doesNotContain("a@example.com");
  }
}
