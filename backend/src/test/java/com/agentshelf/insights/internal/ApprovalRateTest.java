package com.agentshelf.insights.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ApprovalRateTest {

  @Test
  void isUnknownWhenNothingHasEnded() {
    assertThat(ApprovalRate.percent(0, 0, 0)).isNull();
  }

  @Test
  void countsApprovedAmongApprovedRejectedAndExpired() {
    assertThat(ApprovalRate.percent(1, 1, 1)).isEqualTo(33);
    assertThat(ApprovalRate.percent(2, 1, 0)).isEqualTo(67);
    assertThat(ApprovalRate.percent(3, 0, 0)).isEqualTo(100);
    assertThat(ApprovalRate.percent(0, 2, 2)).isZero();
  }
}
