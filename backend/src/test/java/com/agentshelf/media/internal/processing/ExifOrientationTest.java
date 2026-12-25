package com.agentshelf.media.internal.processing;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.media.TestImages;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ExifOrientationTest {

  @Test
  void readsTheOrientationAPhoneWrote() {
    for (int orientation = 1; orientation <= 8; orientation++) {
      assertThat(ExifOrientation.read(TestImages.jpegWithExif(10, 10, orientation)))
          .isEqualTo(orientation);
    }
  }

  @Test
  void isNormalWithoutExif() {
    assertThat(ExifOrientation.read(TestImages.jpeg(10, 10))).isEqualTo(ExifOrientation.NORMAL);
  }

  @Test
  void isNormalForBrokenOrHostileData() {
    byte[] exif = TestImages.jpegWithExif(10, 10, 6);
    for (int cut = 0; cut < 60; cut++) {
      assertThat(ExifOrientation.read(Arrays.copyOf(exif, cut))).isBetween(1, 8);
    }
    assertThat(ExifOrientation.read(TestImages.jpegWithExif(10, 10, 99)))
        .isEqualTo(ExifOrientation.NORMAL);
    assertThat(ExifOrientation.read(new byte[0])).isEqualTo(ExifOrientation.NORMAL);
  }
}
