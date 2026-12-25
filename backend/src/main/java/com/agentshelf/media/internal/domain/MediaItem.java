package com.agentshelf.media.internal.domain;

import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One product photo (ADR 0021): what is known about it, and the keys of its stored files. */
@Entity
@Table(schema = "media", name = "media_item")
public class MediaItem {

  public static final int MAX_ALT_TEXT = 250;
  public static final int MAX_REASON = 200;

  @Id private UUID id;
  private UUID supplierId;
  private UUID productId;
  private String kind;

  @Enumerated(EnumType.STRING)
  private MediaStatus status;

  private @Nullable String rejectionReason;
  private String contentType;
  private @Nullable String originalKey;
  private @Nullable String largeKey;
  private @Nullable String thumbnailKey;
  private long originalBytes;
  private long storedBytes;
  private @Nullable Integer width;
  private @Nullable Integer height;
  private String sha256;
  private @Nullable String altText;
  private int position;
  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected MediaItem() {}

  /** A photo whose original was just stored, waiting for processing. */
  public MediaItem(
      UUID supplierId,
      UUID productId,
      ImageFormat format,
      String originalKey,
      long originalBytes,
      String sha256,
      int position,
      Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.productId = productId;
    this.kind = "PHOTO";
    this.status = MediaStatus.UPLOADED;
    this.contentType = format.contentType();
    this.originalKey = originalKey;
    this.originalBytes = originalBytes;
    this.storedBytes = originalBytes;
    this.sha256 = sha256;
    this.position = position;
    this.createdAt = now;
    this.updatedAt = now;
  }

  /** Processing produced the shown versions. The original stays, privately. */
  public void ready(
      String large, String thumbnail, long derivedBytes, int imageWidth, int imageHeight) {
    requireStatus(MediaStatus.UPLOADED);
    status = MediaStatus.READY;
    largeKey = large;
    thumbnailKey = thumbnail;
    storedBytes = originalBytes + derivedBytes;
    width = imageWidth;
    height = imageHeight;
  }

  /** Not a photo we can show. The reason is shown to the supplier. */
  public void reject(String reason) {
    requireStatus(MediaStatus.UPLOADED);
    status = MediaStatus.REJECTED;
    rejectionReason = reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) : reason;
  }

  /** Hidden at once; the clean-up job deletes the files and then the row. */
  public void delete() {
    status = MediaStatus.DELETED;
  }

  public void describe(@Nullable String text) {
    if (status == MediaStatus.DELETED) {
      throw new DomainException("This photo was deleted.");
    }
    String clean = text == null ? null : text.replaceAll("\\p{Cntrl}", " ").strip();
    if (clean != null && clean.length() > MAX_ALT_TEXT) {
      throw new DomainException(
          "Alt text can be at most " + MAX_ALT_TEXT + " characters.", "altText");
    }
    altText = clean == null || clean.isEmpty() ? null : clean;
  }

  public void moveTo(int newPosition) {
    position = newPosition;
  }

  /** Every stored file of this photo, for the clean-up job. */
  public List<String> storedKeys() {
    List<String> keys = new ArrayList<>();
    for (String key : new @Nullable String[] {originalKey, largeKey, thumbnailKey}) {
      if (key != null) {
        keys.add(key);
      }
    }
    return keys;
  }

  public void forgetOriginal() {
    if (originalKey != null) {
      storedBytes = Math.max(0, storedBytes - originalBytes);
    }
    originalKey = null;
  }

  private void requireStatus(MediaStatus expected) {
    if (status != expected) {
      throw new IllegalStateException("Photo " + id + " is " + status + ", not " + expected);
    }
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public UUID productId() {
    return productId;
  }

  public MediaStatus status() {
    return status;
  }

  public @Nullable String rejectionReason() {
    return rejectionReason;
  }

  public String contentType() {
    return contentType;
  }

  public @Nullable String originalKey() {
    return originalKey;
  }

  public @Nullable String largeKey() {
    return largeKey;
  }

  public @Nullable String thumbnailKey() {
    return thumbnailKey;
  }

  public long storedBytes() {
    return storedBytes;
  }

  public @Nullable Integer width() {
    return width;
  }

  public @Nullable Integer height() {
    return height;
  }

  public @Nullable String altText() {
    return altText;
  }

  public int position() {
    return position;
  }

  public long version() {
    Long v = version;
    return v == null ? 0 : v;
  }

  public Instant createdAt() {
    return createdAt;
  }
}
