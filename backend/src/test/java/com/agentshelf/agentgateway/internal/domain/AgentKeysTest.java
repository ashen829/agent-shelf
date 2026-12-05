package com.agentshelf.agentgateway.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AgentKeysTest {

  @Test
  void aNewKeyHasThePrefixAndEnoughRandomness() {
    AgentKeys.NewKey key = AgentKeys.generate();

    assertThat(key.key()).startsWith("ash_").hasSize(47);
    assertThat(AgentKeys.looksLikeKey(key.key())).isTrue();
    assertThat(key.prefix()).isEqualTo(key.key().substring(0, 8)).startsWith("ash_");
  }

  @Test
  void keysAreDifferentEveryTime() {
    Set<String> keys = new HashSet<>();
    for (int i = 0; i < 1_000; i++) {
      keys.add(AgentKeys.generate().key());
    }

    assertThat(keys).hasSize(1_000);
  }

  @Test
  void onlyTheHashIsKeptAndItIsStable() {
    AgentKeys.NewKey key = AgentKeys.generate();

    assertThat(key.hash()).hasSize(64).matches("[0-9a-f]{64}").isEqualTo(AgentKeys.hash(key.key()));
    assertThat(key.hash()).doesNotContain(key.key());
    assertThat(AgentKeys.hash("ash_" + "a".repeat(43)))
        .isNotEqualTo(AgentKeys.hash("ash_" + "b".repeat(43)));
  }

  @Test
  void knownHashValue() {
    // SHA-256 of "abc", so the algorithm and the encoding can't change by accident.
    assertThat(AgentKeys.hash("abc"))
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }

  @Test
  void recognisesTheShapeOfAKeyAndTurnsAwayAnythingElse() {
    String good = "ash_" + "A".repeat(43);

    assertThat(AgentKeys.looksLikeKey(good)).isTrue();
    assertThat(AgentKeys.looksLikeKey("ash_" + "-_aZ09".repeat(7) + "A")).isTrue();
    assertThat(AgentKeys.looksLikeKey("")).isFalse();
    assertThat(AgentKeys.looksLikeKey("ash_")).isFalse();
    assertThat(AgentKeys.looksLikeKey(good + "A")).isFalse();
    assertThat(AgentKeys.looksLikeKey(good.substring(1))).isFalse();
    assertThat(AgentKeys.looksLikeKey("xyz_" + "A".repeat(43))).isFalse();
    assertThat(AgentKeys.looksLikeKey("ash_" + "A".repeat(42) + "=")).isFalse();
    assertThat(AgentKeys.looksLikeKey("ash_" + "A".repeat(42) + " ")).isFalse();
    assertThat(AgentKeys.looksLikeKey("ash_" + "A".repeat(42) + "\n")).isFalse();
  }

  @Test
  void theKeyIsNeverPrintedByToString() {
    AgentKeys.NewKey key = AgentKeys.generate();

    assertThat(key.toString()).doesNotContain(key.key()).doesNotContain(key.hash());
  }
}
