package com.agentshelf.media.internal.processing;

import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaStatus;
import com.agentshelf.media.internal.persistence.MediaItemRepository;
import com.agentshelf.media.internal.persistence.UploadWindows;
import com.agentshelf.media.internal.storage.FileStorage;
import com.agentshelf.media.internal.storage.MediaProperties;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Background upkeep (ADR 0021): deletes the files of deleted photos and then their rows, removes
 * rejected photos after a day, rejects uploads whose processing never finished, and purges old
 * upload counters. A file that can't be deleted now is tried again on the next run.
 */
@Component
public class MediaCleanUp {

  static final int BATCH = 100;
  static final Duration KEEP_REJECTED = Duration.ofDays(1);
  static final Duration STUCK_AFTER = Duration.ofHours(1);
  static final String STUCK = "Processing didn't finish. Upload the photo again.";
  private static final Logger log = LoggerFactory.getLogger(MediaCleanUp.class);

  private final MediaItemRepository items;
  private final UploadWindows windows;
  private final FileStorage storage;
  private final TransactionTemplate tx;
  private final MediaProperties properties;

  MediaCleanUp(
      MediaItemRepository items,
      UploadWindows windows,
      FileStorage storage,
      TransactionTemplate tx,
      MediaProperties properties) {
    this.items = items;
    this.windows = windows;
    this.storage = storage;
    this.tx = tx;
    this.properties = properties;
  }

  public void run(Instant now) {
    if (!properties.enabled()) {
      return;
    }
    remove(MediaStatus.DELETED, now);
    remove(MediaStatus.REJECTED, now.minus(KEEP_REJECTED));
    rejectStuck(now.minus(STUCK_AFTER));
    tx.executeWithoutResult(status -> windows.purge(now.minus(Duration.ofHours(1))));
  }

  private void remove(MediaStatus status, Instant before) {
    List<MediaItem> batch =
        items.findByStatusAndUpdatedAtBeforeOrderByUpdatedAt(status, before, Limit.of(BATCH));
    for (MediaItem item : batch) {
      try {
        for (String key : item.storedKeys()) {
          storage.delete(
              key.startsWith("originals/") ? FileStorage.Area.PRIVATE : FileStorage.Area.PUBLIC,
              key);
        }
        tx.executeWithoutResult(s -> items.deleteById(item.id()));
      } catch (RuntimeException e) {
        log.warn("Could not remove the files of photo {}; will try again", item.id(), e);
      }
    }
  }

  private void rejectStuck(Instant before) {
    for (MediaItem stuck :
        items.findByStatusAndUpdatedAtBeforeOrderByUpdatedAt(
            MediaStatus.UPLOADED, before, Limit.of(BATCH))) {
      tx.executeWithoutResult(s ->
          items
              .findById(stuck.id())
              .filter(item -> item.status() == MediaStatus.UPLOADED)
              .ifPresent(item -> item.reject(STUCK)));
    }
  }
}
