package com.agentshelf.chat.internal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.chat.internal.model.ChatProperties.Pricing;
import java.math.BigDecimal;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class ChatModelConfigTest {

  private static ChatProperties settings(@Nullable String key, int perDay) {
    return new ChatProperties(
        true,
        key,
        "claude-haiku-5-5",
        null,
        new BigDecimal("20"),
        perDay,
        BigDecimal.TWO,
        false,
        5,
        20,
        BigDecimal.ONE,
        20,
        Duration.ofSeconds(60),
        40,
        3,
        5,
        new Pricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE));
  }

  @Test
  void refusesToStartWithoutAKey() {
    assertThatThrownBy(() -> new ChatModelConfig().claudeChatModel(settings(" ", 50)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("AGENTSHELF_CLAUDE_KEY");
  }

  @Test
  void neverPrintsTheKey() {
    assertThat(settings("sk-secret-value", 50).toString()).doesNotContain("sk-secret-value");
  }

  @Test
  void refusesALimitThatMakesNoSense() {
    assertThatThrownBy(() -> settings("key", 0)).isInstanceOf(IllegalArgumentException.class);
  }
}
