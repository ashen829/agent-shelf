package com.agentshelf.agentgateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class AgentToolCalledTest {

  private static AgentToolCalled with(@Nullable String query) {
    return new AgentToolCalled(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "Bot",
        "t",
        query,
        null,
        null,
        Outcome.OK,
        1,
        Instant.now());
  }

  @Test
  void textIsStrippedAndControlCharactersBecomeSpaces() {
    assertThat(with("  bad\u0000text\u0007 ").query()).isEqualTo("bad text");
  }

  @Test
  void blankTextIsNothing() {
    assertThat(with("   \n ").query()).isNull();
    assertThat(with(null).query()).isNull();
  }

  @Test
  void longTextIsCutToTwoHundredCharactersNotSplittingEmoji() {
    String emoji = "😀".repeat(250);

    String kept = Objects.requireNonNull(with(emoji).query());

    assertThat(kept.codePointCount(0, kept.length())).isEqualTo(200);
    assertThat(kept).isEqualTo("😀".repeat(200));
  }
}
