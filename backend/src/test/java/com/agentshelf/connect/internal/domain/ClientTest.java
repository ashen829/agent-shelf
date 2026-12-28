package com.agentshelf.connect.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ClientTest {

  private static final String ID = "https://claude.ai/oauth/client";
  private static final List<String> REDIRECTS = List.of("https://claude.ai/callback");

  @Test
  void showsAPlainShortName() {
    assertThat(Client.of(ID, ID, " Cla\u202Eude\n ", REDIRECTS).name()).isEqualTo("Claude");
    assertThat(Client.of(ID, ID, "x".repeat(100), REDIRECTS).name()).hasSize(60);
    assertThat(Client.of(ID, ID, "\u200B", REDIRECTS).name()).isEqualTo("claude.ai");
    assertThat(Client.of(ID, ID, null, REDIRECTS).name()).isEqualTo("claude.ai");
  }

  @Test
  void refusesADocumentAboutAnotherClient() {
    assertThatThrownBy(() -> Client.of(ID, ID + "2", "Claude", REDIRECTS))
        .isInstanceOf(InvalidClientException.class);
    assertThatThrownBy(() -> Client.of(ID, null, "Claude", REDIRECTS))
        .isInstanceOf(InvalidClientException.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://claude.ai/callback",
        "javascript:alert(1)",
        "app://callback",
        "https://user@claude.ai/callback",
        "https://claude.ai/callback#x",
        "https://",
        "/callback",
        "http://localhost.evil.example/callback",
        ""
      })
  void refusesUnsafeRedirectAddresses(String address) {
    assertThatThrownBy(() -> Client.of(ID, ID, "Claude", List.of(address)))
        .isInstanceOf(InvalidClientException.class);
  }

  @Test
  void needsOneToTwentyAddresses() {
    assertThatThrownBy(() -> Client.of(ID, ID, "Claude", List.of()))
        .isInstanceOf(InvalidClientException.class);
    assertThatThrownBy(
            () -> Client.of(ID, ID, "Claude", Collections.nCopies(21, REDIRECTS.getFirst())))
        .isInstanceOf(InvalidClientException.class);
  }

  @ParameterizedTest
  @CsvSource({
    "https://claude.ai/callback, true",
    "https://claude.ai:444/callback, false",
    "https://claude.ai/callback?x=1, false",
    "https://claude.ai/Callback, false",
    "http://127.0.0.1:5000/cb, true",
    "http://127.0.0.1/cb, true",
    "http://localhost:5000/cb, false",
    "http://127.0.0.1:5000/cb/x, false",
    "https://127.0.0.1:5000/cb, false"
  })
  void onlyThePortOnThisComputerMayDiffer(String asked, boolean matches) {
    assertThat(
            RedirectAddress.matches(
                List.of("https://claude.ai/callback", "http://127.0.0.1/cb"), asked))
        .isEqualTo(matches);
  }
}
