package com.agentshelf.identity.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.SignupMailbox;
import com.agentshelf.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** While the marketplace is off (the default), nobody can become a buyer. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class BuyerSwitchedOffIT {

  @LocalServerPort private int port;

  @Test
  void thereIsNoSignupOrLogin() {
    BrowserClient browser = BrowserClient.open(port);
    String email = BuyerTestSupport.newEmail();

    assertThat(BuyerTestSupport.signUp(browser, "Hotel", email).statusCode()).isEqualTo(404);
    assertThat(BuyerTestSupport.logIn(browser, email, "x").statusCode()).isEqualTo(404);
    assertThat(SignupMailbox.to(email)).isEmpty();
  }
}
