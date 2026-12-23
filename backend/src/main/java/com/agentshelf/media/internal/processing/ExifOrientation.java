package com.agentshelf.media.internal.processing;

/**
 * Reads the EXIF orientation of a JPEG (1 to 8; 1 when missing or unreadable). Phones store a
 * photo's rotation there instead of rotating the pixels. Re-encoding drops all metadata (ADR 0021),
 * so the rotation must be applied to the pixels first, or portrait photos turn sideways.
 *
 * <p>Untrusted input: every offset is bounds-checked, and the scan stops at the image data.
 */
final class ExifOrientation {

  static final int NORMAL = 1;
  private static final int ORIENTATION_TAG = 0x0112;

  private ExifOrientation() {}

  static int read(byte[] jpeg) {
    try {
      return find(jpeg);
    } catch (IndexOutOfBoundsException e) {
      return NORMAL;
    }
  }

  private static int find(byte[] b) {
    int pos = 2; // after the start-of-image marker
    while (pos + 4 <= b.length && (b[pos] & 0xFF) == 0xFF) {
      int marker = b[pos + 1] & 0xFF;
      int length = ((b[pos + 2] & 0xFF) << 8) | (b[pos + 3] & 0xFF);
      if (marker == 0xDA || length < 2) {
        return NORMAL; // start of scan: no metadata after this
      }
      if (marker == 0xE1 && length >= 8 && startsWithExif(b, pos + 4)) {
        return orientation(b, pos + 10, pos + 2 + length);
      }
      pos += 2 + length;
    }
    return NORMAL;
  }

  private static boolean startsWithExif(byte[] b, int at) {
    return b[at] == 'E'
        && b[at + 1] == 'x'
        && b[at + 2] == 'i'
        && b[at + 3] == 'f'
        && b[at + 4] == 0
        && b[at + 5] == 0;
  }

  /** The TIFF structure inside the APP1 segment: byte order, then the first directory's entries. */
  private static int orientation(byte[] b, int tiff, int end) {
    boolean little = b[tiff] == 'I' && b[tiff + 1] == 'I';
    long ifd = tiff + u32(b, tiff + 4, little);
    if (ifd + 2 > end) {
      return NORMAL;
    }
    int entries = u16(b, (int) ifd, little);
    for (int i = 0; i < entries; i++) {
      int entry = (int) ifd + 2 + i * 12;
      if (entry + 12 > end) {
        return NORMAL;
      }
      if (u16(b, entry, little) == ORIENTATION_TAG) {
        int value = u16(b, entry + 8, little);
        return value >= 1 && value <= 8 ? value : NORMAL;
      }
    }
    return NORMAL;
  }

  private static int u16(byte[] b, int at, boolean little) {
    int first = b[at] & 0xFF;
    int second = b[at + 1] & 0xFF;
    return little ? first | (second << 8) : (first << 8) | second;
  }

  private static long u32(byte[] b, int at, boolean little) {
    long value = 0;
    for (int i = 0; i < 4; i++) {
      long part = b[at + i] & 0xFF;
      value |= little ? part << (8 * i) : part << (8 * (3 - i));
    }
    return value;
  }
}
