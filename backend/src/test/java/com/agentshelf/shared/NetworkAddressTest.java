package com.agentshelf.shared;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NetworkAddressTest {

  @Test
  void anIpv6CustomerIsOneNetwork() {
    assertThat(NetworkAddress.hash("2001:db8:1:2::1"))
        .isEqualTo(NetworkAddress.hash("2001:db8:1:2:ffff::9"))
        .isNotEqualTo(NetworkAddress.hash("2001:db8:1:3::1"));
    assertThat(NetworkAddress.hash("203.0.113.1"))
        .isNotEqualTo(NetworkAddress.hash("203.0.113.2"))
        .doesNotContain("203");
    assertThat(NetworkAddress.hash("unknown")).hasSize(64);
  }
}
