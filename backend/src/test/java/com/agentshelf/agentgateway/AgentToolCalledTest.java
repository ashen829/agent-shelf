package com.agentshelf.agentgateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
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
        Map.of(),
        false,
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
  void filtersAreCleanedCutAndLimited() {
    Map<String, String> raw = new LinkedHashMap<>();
    raw.put("fu\u0000el", " Die\u0007sel ");
    raw.put("blank", "  ");
    raw.put("k".repeat(60), "v".repeat(300));
    for (int i = 0; i < 20; i++) {
      raw.put("f" + i, "x");
    }

    Map<String, String> kept =
        new AgentToolCalled(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Bot",
                "t",
                null,
                null,
                raw,
                true,
                null,
                Outcome.OK,
                1,
                Instant.now())
            .filters();

    assertThat(kept)
        .hasSize(10)
        .containsEntry("fu el", "Die sel")
        .containsEntry("k".repeat(40), "v".repeat(100))
        .doesNotContainKey("blank");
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
