package com.agentshelf.agentgateway.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import org.junit.jupiter.api.Test;

class AgentKeyRulesTest {

  @Test
  void tidiesTheName() {
    assertThat(AgentKeyRules.validName("  Acme   Hardware \t buyer "))
        .isEqualTo("Acme Hardware buyer");
    assertThat(AgentKeyRules.validName("x".repeat(60))).hasSize(60);
  }

  @Test
  void refusesBlankLongAndControlCharacterNames() {
    assertThatThrownBy(() -> AgentKeyRules.validName("   "))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("1 to 60");
    assertThatThrownBy(() -> AgentKeyRules.validName("x".repeat(61)))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> AgentKeyRules.validName("bad\u0007name"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("control");
  }

  @Test
  void allowsTwentyActiveKeysAndNotMore() {
    assertThatCode(() -> AgentKeyRules.checkRoomForAnother(19)).doesNotThrowAnyException();
    assertThatThrownBy(() -> AgentKeyRules.checkRoomForAnother(20))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("at most 20");
  }
}
