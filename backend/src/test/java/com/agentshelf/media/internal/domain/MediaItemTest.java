package com.agentshelf.media.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MediaItemTest {

  private static MediaItem uploaded() {
    return new MediaItem(
        UUID.randomUUID(),
        UUID.randomUUID(),
        ImageFormat.JPEG,
        "originals/s/k",
        1_000,
        "a".repeat(64),
        0,
        Instant.now());
  }

  @Test
  void becomesReadyWithItsVersionsAndCountsTheirStorage() {
    MediaItem item = uploaded();

    item.ready("photos/x/large.jpg", "photos/x/thumbnail.jpg", 500, 800, 600);

    assertThat(item.status()).isEqualTo(MediaStatus.READY);
    assertThat(item.storedBytes()).isEqualTo(1_500);
    assertThat(item.storedKeys())
        .containsExactly("originals/s/k", "photos/x/large.jpg", "photos/x/thumbnail.jpg");
  }

  @Test
  void aRejectedPhotoKeepsAShortReasonAndCanDropItsOriginal() {
    MediaItem item = uploaded();

    item.reject("x".repeat(300));
    item.forgetOriginal();

    assertThat(item.rejectionReason()).hasSize(MediaItem.MAX_REASON);
    assertThat(item.storedBytes()).isZero();
    assertThat(item.storedKeys()).isEmpty();
  }

  @Test
  void onlyAWaitingPhotoCanBeProcessed() {
    MediaItem item = uploaded();
    item.delete();

    assertThatThrownBy(() -> item.ready("l", "t", 1, 1, 1))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void altTextIsTrimmedLimitedAndCleanOfControlCharacters() {
    MediaItem item = uploaded();

    item.describe("  Red\tbrick\n wall ");
    assertThat(item.altText()).isEqualTo("Red brick  wall");
    item.describe("   ");
    assertThat(item.altText()).isNull();
    assertThatThrownBy(() -> item.describe("x".repeat(251))).isInstanceOf(DomainException.class);
  }
}
