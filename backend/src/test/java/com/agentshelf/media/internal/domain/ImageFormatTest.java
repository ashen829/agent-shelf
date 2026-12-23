package com.agentshelf.media.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.media.TestImages;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ImageFormatTest {

  @Test
  void recognisesTheAcceptedFormatsByTheirBytes() {
    assertThat(ImageFormat.sniff(TestImages.jpeg(10, 10))).contains(ImageFormat.JPEG);
    assertThat(ImageFormat.sniff(TestImages.transparentPng(10, 10))).contains(ImageFormat.PNG);
    assertThat(ImageFormat.sniff(TestImages.WEBP)).contains(ImageFormat.WEBP);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>",
        "<html><body>not a picture</body></html>",
        "GIF89a",
        "RIFF....WAVE",
        ""
      })
  void refusesEverythingElse(String content) {
    assertThat(ImageFormat.sniff(content.getBytes(StandardCharsets.UTF_8))).isEmpty();
  }

  @Test
  void aShortFileIsNotAnImage() {
    assertThat(ImageFormat.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
  }
}
