package com.agentshelf.media.internal.application;

import com.agentshelf.media.internal.domain.ImageFormat;
import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.persistence.MediaItemRepository;
import com.agentshelf.media.internal.persistence.UploadWindows;
import com.agentshelf.media.internal.storage.FileStorage;
import com.agentshelf.media.internal.storage.MediaProperties;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.TooManyRequestsException;
import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The one way an image gets in, for photos and logos: rate limit, type by its bytes, size and
 * storage quota, then stored privately and queued for processing (ADR 0021).
 */
@Component
class Uploads {

  /** A checked original whose file is about to be stored under {@code key}. */
  record Original(ImageFormat format, String key, long bytes, String sha256) {}

  private final MediaItemRepository items;
  private final UploadWindows windows;
  private final FileStorage storage;
  private final MediaProperties properties;
  private final Scheduler scheduler;
  private final OneTimeTask<String> processPhotoTask;

  Uploads(
      MediaItemRepository items,
      UploadWindows windows,
      FileStorage storage,
      MediaProperties properties,
      Scheduler scheduler,
      OneTimeTask<String> processPhotoTask) {
    this.items = items;
    this.windows = windows;
    this.storage = storage;
    this.properties = properties;
    this.scheduler = scheduler;
    this.processPhotoTask = processPhotoTask;
  }

  /** Counts an upload, refused ones included. */
  void count(UUID supplierId, Instant now) {
    if (windows.count(supplierId, now) > properties.uploadsPerMinute()) {
      long wait =
          ChronoUnit.SECONDS.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusSeconds(60));
      throw new TooManyRequestsException("Too many uploads at once. Try again in a minute.", wait);
    }
  }

  /** Checks the file, saves the item made from it, stores the original and queues processing. */
  MediaItem store(
      UUID supplierId, byte[] content, Instant now, Function<Original, MediaItem> toItem) {
    if (content.length == 0) {
      throw new DomainException("The file is empty.", "file");
    }
    if (content.length > PhotoService.MAX_FILE_BYTES) {
      throw new DomainException("A photo can be at most 10 MB.", "file");
    }
    ImageFormat format =
        ImageFormat.sniff(content)
            .orElseThrow(
                () -> new DomainException("This file is not a JPEG, PNG or WebP image.", "file"));
    if (items.storedBytes(supplierId) + content.length > properties.quota().toBytes()) {
      throw new DomainException(
          "Your photo storage is full. Delete photos you no longer need to make room.", "file");
    }
    // 128 random bits: storage keys can't be guessed from each other.
    String key = "originals/" + supplierId + "/" + UUID.randomUUID().toString().replace("-", "");
    MediaItem item =
        items.saveAndFlush(
            toItem.apply(new Original(format, key, content.length, sha256(content))));
    // If storing fails the transaction rolls back, so no row points to a missing file.
    storage.put(FileStorage.Area.PRIVATE, key, content, format.contentType());
    scheduler.scheduleIfNotExists(
        processPhotoTask.instance(item.id().toString(), item.id().toString()), now);
    // The scheduler can only see the new task after commit: nudge it so it starts right away.
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            scheduler.triggerCheckForDueExecutions();
          }
        });
    return item;
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
