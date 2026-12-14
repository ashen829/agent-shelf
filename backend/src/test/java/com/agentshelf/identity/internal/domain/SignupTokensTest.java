package com.agentshelf.identity.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SignupTokensTest {

  @Test
  void tokensAreLongRandomAndUrlSafe() {
    String one = SignupTokens.newToken();
    String two = SignupTokens.newToken();

    assertThat(one).hasSize(43).matches("[A-Za-z0-9_-]+").isNotEqualTo(two);
    assertThat(SignupTokens.looksValid(one)).isTrue();
  }

  @Test
  void anythingElseDoesNotLookLikeAToken() {
    assertThat(SignupTokens.looksValid("")).isFalse();
    assertThat(SignupTokens.looksValid("short")).isFalse();
    assertThat(SignupTokens.looksValid("a".repeat(42) + "!")).isFalse();
    assertThat(SignupTokens.looksValid("a".repeat(44))).isFalse();
  }

  @Test
  void onlyTheHashIsStoredAndItIsStable() {
    String token = SignupTokens.newToken();

    assertThat(SignupTokens.hash(token))
        .matches("[0-9a-f]{64}")
        .isEqualTo(SignupTokens.hash(token));
    assertThat(SignupTokens.hash(token)).doesNotContain(token);
  }
}
