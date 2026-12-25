package com.agentshelf.media.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SkuCandidatesTest {

  @Test
  void theFileNameWithoutItsExtensionIsTheSku() {
    assertThat(PhotoService.skuCandidates("CHAIR-1.jpg")).containsExactly("CHAIR-1");
    assertThat(PhotoService.skuCandidates("photos/2026/CHAIR-1.JPEG")).containsExactly("CHAIR-1");
    assertThat(PhotoService.skuCandidates("C:\\fotos\\CHAIR-1.png")).containsExactly("CHAIR-1");
    assertThat(PhotoService.skuCandidates("NOEXT")).containsExactly("NOEXT");
  }

  @Test
  void aNumberSuffixMayMarkMorePhotosOfOneProduct() {
    assertThat(PhotoService.skuCandidates("CHAIR-1_2.jpg")).containsExactly("CHAIR-1_2", "CHAIR-1");
    assertThat(PhotoService.skuCandidates("CHAIR-1 (12).webp"))
        .containsExactly("CHAIR-1 (12)", "CHAIR-1");
    // A dash is part of many SKUs, so it is never taken as a number suffix.
    assertThat(PhotoService.skuCandidates("BOLT-10.jpg")).containsExactly("BOLT-10");
    assertThat(PhotoService.skuCandidates("A_123.jpg")).containsExactly("A_123");
  }

  @Test
  void namesThatCannotBeASkuGiveNothing() {
    assertThat(PhotoService.skuCandidates(null)).isEmpty();
    assertThat(PhotoService.skuCandidates(".jpg")).containsExactly(".jpg");
    assertThat(PhotoService.skuCandidates("folder/")).isEmpty();
    assertThat(PhotoService.skuCandidates("x".repeat(101) + ".jpg")).isEmpty();
  }
}
