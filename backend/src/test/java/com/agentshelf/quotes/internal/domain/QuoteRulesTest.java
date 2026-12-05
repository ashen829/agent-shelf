package com.agentshelf.quotes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.quotes.RequestedItem;
import com.agentshelf.shared.DomainException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class QuoteRulesTest {

  private static final UUID A = UUID.fromString("0193a0b4-0000-7000-8000-00000000000a");
  private static final UUID B = UUID.fromString("0193a0b4-0000-7000-8000-00000000000b");

  @Test
  void buyerRefIsStrippedAndKeptShortAndPlain() {
    assertThat(QuoteRules.validBuyerRef("  PO-2026-17 ")).isEqualTo("PO-2026-17");
    assertThat(QuoteRules.validBuyerRef("x".repeat(64))).hasSize(64);
    assertThatThrownBy(() -> QuoteRules.validBuyerRef(null)).isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> QuoteRules.validBuyerRef("   ")).hasMessageContaining("empty");
    assertThatThrownBy(() -> QuoteRules.validBuyerRef("x".repeat(65)))
        .hasMessageContaining("at most 64");
    assertThatThrownBy(() -> QuoteRules.validBuyerRef("a\u0000b"))
        .hasMessageContaining("control characters");
  }

  @Test
  void notesMayHaveLineBreaksButNoOtherControlCharacters() {
    assertThat(QuoteRules.validNotes("  line one\nline two\ttabbed "))
        .isEqualTo("line one\nline two\ttabbed");
    assertThat(QuoteRules.validNotes("   ")).isNull();
    assertThat(QuoteRules.validNotes(null)).isNull();
    assertThat(QuoteRules.validNotes("x".repeat(1000))).hasSize(1000);
    assertThatThrownBy(() -> QuoteRules.validNotes("x".repeat(1001)))
        .hasMessageContaining("at most 1000");
    assertThatThrownBy(() -> QuoteRules.validNotes("bad\u0007bell"))
        .hasMessageContaining("control characters");
  }

  @Test
  void areaIsOptionalShortAndPlain() {
    assertThat(QuoteRules.validArea(" Colombo ")).isEqualTo("Colombo");
    assertThat(QuoteRules.validArea("")).isNull();
    assertThatThrownBy(() -> QuoteRules.validArea("x".repeat(101)))
        .hasMessageContaining("at most 100");
    assertThatThrownBy(() -> QuoteRules.validArea("a\nb"))
        .hasMessageContaining("control characters");
  }

  @Test
  void errorMessagesNeverRepeatTheAgentsText() {
    assertThatThrownBy(() -> QuoteRules.validBuyerRef("secret\u0000value"))
        .hasMessageNotContaining("secret");
    assertThatThrownBy(() -> QuoteRules.validNotes("secret\u0007value" + "x".repeat(2000)))
        .hasMessageNotContaining("secret");
  }

  @Test
  void theFingerprintIgnoresLineOrderAreaCaseAndSpaces() {
    var one =
        QuoteRules.fingerprint(
            List.of(new RequestedItem(A, 5), new RequestedItem(B, 2)), "Colombo  Fort", "n");
    var two =
        QuoteRules.fingerprint(
            List.of(new RequestedItem(B, 2), new RequestedItem(A, 5)), " colombo fort ", "n");

    assertThat(one).isEqualTo(two).matches("[0-9a-f]{64}");
  }

  @Test
  void theFingerprintChangesWithAnyPartOfTheRequest() {
    var base = QuoteRules.fingerprint(List.of(new RequestedItem(A, 5)), "Colombo", "n");

    assertThat(QuoteRules.fingerprint(List.of(new RequestedItem(A, 6)), "Colombo", "n"))
        .isNotEqualTo(base);
    assertThat(QuoteRules.fingerprint(List.of(new RequestedItem(B, 5)), "Colombo", "n"))
        .isNotEqualTo(base);
    assertThat(QuoteRules.fingerprint(List.of(new RequestedItem(A, 5)), "Kandy", "n"))
        .isNotEqualTo(base);
    assertThat(QuoteRules.fingerprint(List.of(new RequestedItem(A, 5)), "Colombo", "other"))
        .isNotEqualTo(base);
    assertThat(QuoteRules.fingerprint(List.of(new RequestedItem(A, 5)), null, null))
        .isNotEqualTo(base);
  }
}
