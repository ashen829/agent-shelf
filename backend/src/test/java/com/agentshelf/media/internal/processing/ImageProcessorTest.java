package com.agentshelf.media.internal.processing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.media.TestImages;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ImageProcessorTest {

  private final ImageProcessor processor = new ImageProcessor(40_000_000);

  @Test
  void makesALargeVersionAndAThumbnailKeepingTheShape() throws Exception {
    ImageProcessor.Processed done = processor.process(TestImages.jpeg(3000, 1500));

    BufferedImage large = TestImages.read(done.large());
    BufferedImage thumbnail = TestImages.read(done.thumbnail());
    assertThat(done.contentType()).isEqualTo("image/jpeg");
    assertThat(done.extension()).isEqualTo("jpg");
    assertThat(large.getWidth()).isEqualTo(2000);
    assertThat(large.getHeight()).isEqualTo(1000);
    assertThat(thumbnail.getWidth()).isEqualTo(400);
    assertThat(thumbnail.getHeight()).isEqualTo(200);
    assertThat(done.width()).isEqualTo(3000);
    assertThat(done.height()).isEqualTo(1500);
  }

  @Test
  void neverMakesASmallPhotoBigger() throws Exception {
    ImageProcessor.Processed done = processor.process(TestImages.jpeg(300, 200));

    assertThat(TestImages.read(done.large()).getWidth()).isEqualTo(300);
    assertThat(TestImages.read(done.thumbnail()).getWidth()).isEqualTo(300);
  }

  @Test
  void keepsTransparencyAsPng() throws Exception {
    ImageProcessor.Processed done = processor.process(TestImages.transparentPng(800, 600));

    assertThat(done.contentType()).isEqualTo("image/png");
    BufferedImage large = TestImages.read(done.large());
    assertThat(large.getColorModel().hasAlpha()).isTrue();
    assertThat(large.getRGB(large.getWidth() - 1, 0) >>> 24).as("transparent half").isZero();
  }

  @Test
  void readsWebP() throws Exception {
    ImageProcessor.Processed done = processor.process(TestImages.WEBP);

    assertThat(done.width()).isEqualTo(1);
    assertThat(TestImages.read(done.large())).isNotNull();
  }

  @Test
  void appliesThePhonesRotationThenDropsAllMetadataIncludingGps() throws Exception {
    byte[] upload = TestImages.jpegWithExif(300, 100, 6); // turned right
    assertThat(contains(upload, "Exif")).isTrue();

    ImageProcessor.Processed done = processor.process(upload);

    BufferedImage large = TestImages.read(done.large());
    assertThat(large.getWidth()).isEqualTo(100);
    assertThat(large.getHeight()).isEqualTo(300);
    assertThat(done.width()).isEqualTo(100);
    assertThat(contains(done.large(), "Exif")).isFalse();
    assertThat(contains(done.thumbnail(), "Exif")).isFalse();
  }

  @Test
  void refusesAHeaderClaimingTooManyPixelsWithoutDecodingIt() {
    byte[] bomb = TestImages.pngHeaderClaiming(100_000, 100_000);
    assertThat(bomb.length).isLessThan(100);

    assertThatThrownBy(() -> processor.process(bomb))
        .isInstanceOf(ImageProcessor.RejectedImage.class)
        .hasMessageContaining("100000 × 100000 pixels")
        .hasMessageContaining("40 megapixels");
  }

  @Test
  void refusesFilesThatAreNotAcceptedImages() {
    assertThatThrownBy(() -> processor.process("<svg/>".getBytes(StandardCharsets.UTF_8)))
        .isInstanceOf(ImageProcessor.RejectedImage.class)
        .hasMessage("This file is not a JPEG, PNG or WebP image.");
  }

  @Test
  void refusesADamagedImage() {
    byte[] damaged = Arrays.copyOf(TestImages.jpeg(200, 200), 40);

    assertThatThrownBy(() -> processor.process(damaged))
        .isInstanceOf(ImageProcessor.RejectedImage.class)
        .hasMessageContaining("damaged");
  }

  @Test
  void turnsEveryExifOrientationTheRightWay() {
    BufferedImage source = TestImages.read(TestImages.jpeg(40, 20));
    for (int orientation = 1; orientation <= 8; orientation++) {
      BufferedImage turned = ImageProcessor.orient(source, orientation);
      boolean swapped = orientation >= 5;
      assertThat(turned.getWidth()).as("orientation " + orientation).isEqualTo(swapped ? 20 : 40);
      assertThat(turned.getHeight()).as("orientation " + orientation).isEqualTo(swapped ? 40 : 20);
    }
  }

  private static boolean contains(byte[] bytes, String text) {
    return new String(bytes, StandardCharsets.ISO_8859_1).contains(text);
  }
}
