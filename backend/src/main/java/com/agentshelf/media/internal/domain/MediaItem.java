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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One product photo or video link (ADR 0021). For a photo: what is known about it, and the keys of
 * its stored files. For a video: only the checked link; nothing is stored.
 */
@Entity
@Table(schema = "media", name = "media_item")
public class MediaItem {

  public static final int MAX_ALT_TEXT = 250;
  public static final int MAX_REASON = 200;

  @Id private UUID id;
  private UUID supplierId;

  /** Null for a logo only. */
  private @Nullable UUID productId;

  @Enumerated(EnumType.STRING)
  private MediaKind kind;

  @Enumerated(EnumType.STRING)
  private MediaStatus status;

  private @Nullable String rejectionReason;
  private @Nullable String contentType;
  private @Nullable String originalKey;
  private @Nullable String largeKey;
  private @Nullable String thumbnailKey;
  private long originalBytes;
  private long storedBytes;
  private @Nullable Integer width;
  private @Nullable Integer height;
  private @Nullable String sha256;

  @Enumerated(EnumType.STRING)
  private VideoLink.@Nullable Provider videoProvider;

  private @Nullable String videoId;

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
    this.kind = MediaKind.PHOTO;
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

  /** A supplier's logo whose original was just stored, waiting for processing. */
  public static MediaItem logo(
      UUID supplierId,
      ImageFormat format,
      String originalKey,
      long originalBytes,
      String sha256,
      Instant now) {
    MediaItem item = new MediaItem();
    item.id = Ids.newId();
    item.supplierId = supplierId;
    item.kind = MediaKind.LOGO;
    item.status = MediaStatus.UPLOADED;
    item.contentType = format.contentType();
    item.originalKey = originalKey;
    item.originalBytes = originalBytes;
    item.storedBytes = originalBytes;
    item.sha256 = sha256;
    item.createdAt = now;
    item.updatedAt = now;
    return item;
  }

  /** A link to a video: shown at once, nothing to store or process. */
  public MediaItem(UUID supplierId, UUID productId, VideoLink video, int position, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.productId = productId;
    this.kind = MediaKind.VIDEO;
    this.status = MediaStatus.READY;
    this.videoProvider = video.provider();
    this.videoId = video.videoId();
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
      throw new DomainException("This item was deleted.");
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

  /** The product of a photo or video. A logo has none. */
  public UUID productId() {
    return Objects.requireNonNull(productId, "A logo has no product");
  }

  public MediaKind kind() {
    return kind;
  }

  /** The video this item links to; empty for a photo. */
  public Optional<VideoLink> video() {
    VideoLink.Provider provider = videoProvider;
    String id = videoId;
    return provider == null || id == null
        ? Optional.empty()
        : Optional.of(new VideoLink(provider, id));
  }

  public MediaStatus status() {
    return status;
  }

  public @Nullable String rejectionReason() {
    return rejectionReason;
  }

  public @Nullable String contentType() {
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
