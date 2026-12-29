package com.agentshelf.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.notifications.EmailException;
import org.junit.jupiter.api.Test;

class EmailExceptionTest {

  @Test
  void itNamesTheProblemButNotTheAddress() {
    EmailException e =
        new EmailException(
            "Could not send an email",
            new IllegalStateException(new IllegalArgumentException("550 nadia@hotel.example")));

    assertThat(e)
        .hasMessage("Could not send an email (IllegalStateException, IllegalArgumentException)")
        .hasNoCause();
  }
}
