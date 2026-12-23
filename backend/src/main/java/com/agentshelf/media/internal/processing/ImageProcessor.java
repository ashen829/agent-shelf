package com.agentshelf.media.internal.processing;

import com.agentshelf.media.internal.domain.ImageFormat;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

/**
 * Turns an uploaded photo into the versions shown to buyers (ADR 0021), or says why it can't. Only
 * JPEG, PNG and WebP, recognised by their bytes. The size is read from the header and checked
 * before anything is decoded, so a small file that claims billions of pixels is refused cheaply.
 * Re-encoding drops all metadata, GPS position included, after the EXIF rotation is applied.
 */
public final class ImageProcessor {

  public static final int LARGE = 2000;
  public static final int THUMBNAIL = 400;
  private static final float JPEG_QUALITY = 0.85f;

  /** A photo the supplier sent that we won't show. The message is for the supplier. */
  public static final class RejectedImage extends Exception {
    private static final long serialVersionUID = 1L;

    public RejectedImage(String message) {
      super(message);
    }
  }

  /** The versions to store, and the photo's size after rotation. */
  public record Processed(
      byte[] large,
      byte[] thumbnail,
      String contentType,
      String extension,
      int width,
      int height) {}

  static {
    // Plug-ins (TwelveMonkeys JPEG and WebP) are found once; no temporary files while reading.
    ImageIO.scanForPlugins();
    ImageIO.setUseCache(false);
  }

  private final long maxPixels;

  public ImageProcessor(long maxPixels) {
    this.maxPixels = maxPixels;
  }

  public Processed process(byte[] original) throws RejectedImage {
    ImageFormat format =
        ImageFormat.sniff(original)
            .orElseThrow(() -> new RejectedImage("This file is not a JPEG, PNG or WebP image."));
    BufferedImage image = decode(original, format);
    if (format == ImageFormat.JPEG) {
      image = orient(image, ExifOrientation.read(original));
    }
    boolean transparent = image.getColorModel().hasAlpha();
    BufferedImage large = fit(image, LARGE, transparent);
    BufferedImage thumbnail = fit(image, THUMBNAIL, transparent);
    return transparent
        ? new Processed(
            png(large), png(thumbnail), "image/png", "png", image.getWidth(), image.getHeight())
        : new Processed(
            jpeg(large), jpeg(thumbnail), "image/jpeg", "jpg", image.getWidth(), image.getHeight());
  }

  private BufferedImage decode(byte[] bytes, ImageFormat format) throws RejectedImage {
    try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
      if (input == null || !readers.hasNext()) {
        throw new RejectedImage("This " + name(format) + " file can't be read.");
      }
      ImageReader reader = readers.next();
      try {
        // Metadata is never parsed: less untrusted input to read, and it is dropped anyway.
        reader.setInput(input, true, true);
        long width = reader.getWidth(0);
        long height = reader.getHeight(0);
        if (width <= 0 || height <= 0) {
          throw new RejectedImage("This " + name(format) + " file has no picture in it.");
        }
        if (width * height > maxPixels) {
          throw new RejectedImage(
              "This photo is "
                  + width
                  + " × "
                  + height
                  + " pixels. The largest we accept is "
                  + (maxPixels / 1_000_000)
                  + " megapixels.");
        }
        return reader.read(0);
      } finally {
        reader.dispose();
      }
    } catch (IOException | RuntimeException e) {
      throw new RejectedImage("This " + name(format) + " file is damaged and can't be read.");
    }
  }

  /** Applies an EXIF orientation (2 to 8) to the pixels. */
  static BufferedImage orient(BufferedImage image, int orientation) {
    if (orientation <= ExifOrientation.NORMAL || orientation > 8) {
      return image;
    }
    int w = image.getWidth();
    int h = image.getHeight();
    boolean swap = orientation >= 5;
    AffineTransform t = new AffineTransform();
    switch (orientation) {
      case 2 -> t.setTransform(-1, 0, 0, 1, w, 0); // mirrored left-right
      case 3 -> t.setTransform(-1, 0, 0, -1, w, h); // upside down
      case 4 -> t.setTransform(1, 0, 0, -1, 0, h); // mirrored top-bottom
      case 5 -> t.setTransform(0, 1, 1, 0, 0, 0); // mirrored and turned
      case 6 -> t.setTransform(0, 1, -1, 0, h, 0); // turned right
      case 7 -> t.setTransform(0, -1, -1, 0, h, w); // mirrored and turned
      case 8 -> t.setTransform(0, -1, 1, 0, 0, w); // turned left
      default -> {
        return image;
      }
    }
    BufferedImage turned =
        new BufferedImage(swap ? h : w, swap ? w : h, normalType(image.getColorModel().hasAlpha()));
    Graphics2D g = turned.createGraphics();
    try {
      g.drawImage(image, t, null);
    } finally {
      g.dispose();
    }
    return turned;
  }

  /**
   * Scales down so the longest side is at most {@code limit}, never up. Halves step by step, then
   * finishes in one go: much sharper than one big jump.
   */
  static BufferedImage fit(BufferedImage image, int limit, boolean transparent) {
    int w = image.getWidth();
    int h = image.getHeight();
    double scale = Math.min(1.0, (double) limit / Math.max(w, h));
    int targetW = Math.max(1, (int) Math.round(w * scale));
    int targetH = Math.max(1, (int) Math.round(h * scale));
    BufferedImage current = copy(image, w, h, transparent);
    while (current.getWidth() / 2 >= targetW && current.getHeight() / 2 >= targetH) {
      current = copy(current, current.getWidth() / 2, current.getHeight() / 2, transparent);
    }
    if (current.getWidth() != targetW || current.getHeight() != targetH) {
      current = copy(current, targetW, targetH, transparent);
    }
    return current;
  }

  private static BufferedImage copy(BufferedImage source, int w, int h, boolean transparent) {
    BufferedImage target = new BufferedImage(w, h, normalType(transparent));
    Graphics2D g = target.createGraphics();
    try {
      g.setRenderingHint(
          RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
      if (!transparent) {
        // A JPEG has no transparency: anything see-through becomes white, not black.
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
      }
      g.drawImage(source, 0, 0, w, h, null);
    } finally {
      g.dispose();
    }
    return target;
  }

  private static int normalType(boolean transparent) {
    return transparent ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
  }

  private static byte[] jpeg(BufferedImage image) {
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
      writer.setOutput(stream);
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(JPEG_QUALITY);
      writer.write(null, new IIOImage(image, null, null), param);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      writer.dispose();
    }
    return out.toByteArray();
  }

  private static byte[] png(BufferedImage image) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "png", out);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  private static String name(ImageFormat format) {
    return format.name().toUpperCase(Locale.ROOT).equals("WEBP") ? "WebP" : format.name();
  }
}
