package com.agentshelf.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.identity.SignupEmailRequested;
import com.agentshelf.identity.SignupEmailRequested.Kind;
import com.agentshelf.notifications.Email;
import org.junit.jupiter.api.Test;

class SignupEmailsTest {

  @Test
  void theVerifyEmailCarriesTheLinkAndSaysWhatToDoIfItWasNotYou() {
    Email email =
        SignupEmails.compose(
            new SignupEmailRequested(
                "a@example.com", Kind.VERIFY, "https://app.example/verify-email?token=abc"));

    assertThat(email.to()).isEqualTo("a@example.com");
    assertThat(email.subject()).isEqualTo("Finish signing up for AgentShelf");
    assertThat(email.body())
        .contains("https://app.example/verify-email?token=abc")
        .contains("expires in 24 hours")
        .contains("If you didn't sign up, ignore this email");
  }

  @Test
  void aRegisteredAddressIsToldToLogIn() {
    Email email =
        SignupEmails.compose(
            new SignupEmailRequested(
                "a@example.com", Kind.ALREADY_REGISTERED, "https://app.example/login"));

    assertThat(email.subject()).isEqualTo("You already have an AgentShelf account");
    assertThat(email.body()).contains("https://app.example/login").doesNotContain("token");
  }

  @Test
  void theEventNeverPrintsTheLink() {
    assertThat(new SignupEmailRequested("a@example.com", Kind.VERIFY, "secret-link").toString())
        .doesNotContain("secret-link")
        .doesNotContain("a@example.com");
  }
}
