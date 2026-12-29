package com.agentshelf.chat.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VisitorSecretTest {

  @Test
  void isRandomAndNeverShown() {
    VisitorSecret one = VisitorSecret.create();

    assertThat(one).isNotEqualTo(VisitorSecret.create());
    assertThat(VisitorSecret.of(one.value())).contains(one);
    assertThat(one.toString()).doesNotContain(one.value());
    assertThat(one.owner().hash()).hasSize(64).isNotEqualTo(one.value());
    assertThat(one.owner()).isEqualTo(new VisitorSecret(one.value()).owner());
  }

  @Test
  void takesOnlyWhatWeCouldHaveMade() {
    assertThat(VisitorSecret.of(null)).isEmpty();
    assertThat(VisitorSecret.of("")).isEmpty();
    assertThat(VisitorSecret.of("a".repeat(42))).isEmpty();
    assertThat(VisitorSecret.of("a".repeat(44))).isEmpty();
    assertThat(VisitorSecret.of("a".repeat(42) + "'")).isEmpty();
  }

  @Test
  void anIpv6CustomerIsOneNetwork() {
    assertThat(VisitorSecret.network("2001:db8:1:2::1"))
        .isEqualTo(VisitorSecret.network("2001:db8:1:2:ffff::9"))
        .isNotEqualTo(VisitorSecret.network("2001:db8:1:3::1"));
    assertThat(VisitorSecret.network("203.0.113.1"))
        .isNotEqualTo(VisitorSecret.network("203.0.113.2"))
        .doesNotContain("203");
    assertThat(VisitorSecret.network("unknown")).hasSize(64);
  }
}
