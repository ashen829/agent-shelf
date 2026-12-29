package com.agentshelf.media.internal.processing;

import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaKind;
import com.agentshelf.media.internal.domain.MediaStatus;
import com.agentshelf.media.internal.persistence.MediaItemRepository;
import com.agentshelf.media.internal.storage.FileStorage;
import com.agentshelf.media.internal.storage.MediaProperties;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Processes one uploaded photo in the background (a db-scheduler task, ADR 0021). Storage calls run
 * outside database transactions; the photo's row changes only at the end, and only if it is still
 * waiting, so a photo deleted meanwhile leaves nothing behind.
 */
@Component
public class PhotoProcessing {

  static final int MAX_ATTEMPTS = 3;
  static final String FAILED = "We couldn't process this photo. Upload it again.";
  private static final Logger log = LoggerFactory.getLogger(PhotoProcessing.class);

  /** One decode at a time per instance: a 40-megapixel photo needs about 160 MB while decoding. */
  private static final Semaphore DECODING = new Semaphore(1);

  private final MediaItemRepository items;
  private final FileStorage storage;
  private final ImageProcessor processor;
  private final TransactionTemplate tx;

  PhotoProcessing(
      MediaItemRepository items,
      FileStorage storage,
      MediaProperties properties,
      TransactionTemplate tx) {
    this.items = items;
    this.storage = storage;
    this.processor = new ImageProcessor(properties.maxPixels());
    this.tx = tx;
  }

  /**
   * @param previousFailures how often this run already failed; on the last attempt the photo is
   *     rejected instead of retried
   */
  public void run(UUID id, int previousFailures) {
    try {
      runOnce(id);
    } catch (RuntimeException e) {
      if (previousFailures + 1 < MAX_ATTEMPTS) {
        log.warn(
            "Photo {} failed to process (attempt {}), will retry", id, previousFailures + 1, e);
        throw e;
      }
      log.error("Photo {} failed to process for good", id, e);
      reject(id, FAILED);
    }
  }

  private void runOnce(UUID id) {
    MediaItem waiting = tx.execute(status -> items.findById(id).orElse(null));
    if (waiting == null
        || waiting.status() != MediaStatus.UPLOADED
        || waiting.originalKey() == null) {
      return;
    }
    byte[] original = storage.get(FileStorage.Area.PRIVATE, waiting.originalKey());
    ImageProcessor.Processed processed;
    try {
      processed = decodeOneAtATime(original);
    } catch (ImageProcessor.RejectedImage rejected) {
      reject(id, String.valueOf(rejected.getMessage()));
      return;
    }
    String base = "photos/" + UUID.randomUUID().toString().replace("-", "");
    String large = base + "/large." + processed.extension();
    String thumbnail = base + "/thumbnail." + processed.extension();
    storage.put(FileStorage.Area.PUBLIC, large, processed.large(), processed.contentType());
    storage.put(FileStorage.Area.PUBLIC, thumbnail, processed.thumbnail(), processed.contentType());
    Boolean saved =
        tx.execute(status -> {
          MediaItem item = items.findById(id).orElse(null);
          if (item == null || item.status() != MediaStatus.UPLOADED) {
            return false;
          }
          item.ready(
              large,
              thumbnail,
              processed.large().length + processed.thumbnail().length,
              processed.width(),
              processed.height());
          if (item.kind() == MediaKind.LOGO) {
            // The new logo is shown from now on; earlier ones go.
            items.findLogos(item.supplierId()).stream()
                .filter(old -> !old.id().equals(id) && old.createdAt().isBefore(item.createdAt()))
                .forEach(MediaItem::delete);
          }
          return true;
        });
    if (!Boolean.TRUE.equals(saved)) {
      // Deleted while it was processed: nothing may point to these files, so they go now.
      storage.delete(FileStorage.Area.PUBLIC, large);
      storage.delete(FileStorage.Area.PUBLIC, thumbnail);
    }
  }

  private ImageProcessor.Processed decodeOneAtATime(byte[] original)
      throws ImageProcessor.RejectedImage {
    DECODING.acquireUninterruptibly();
    try {
      return processor.process(original);
    } finally {
      DECODING.release();
    }
  }

  /** Rejects a waiting photo and deletes its original: a rejected photo uses no storage. */
  private void reject(UUID id, String reason) {
    @Nullable String original =
        tx.execute(status -> {
          MediaItem item = items.findById(id).orElse(null);
          if (item == null || item.status() != MediaStatus.UPLOADED) {
            return null;
          }
          String key = item.originalKey();
          item.reject(reason);
          item.forgetOriginal();
          return key;
        });
    if (original != null) {
      try {
        storage.delete(FileStorage.Area.PRIVATE, original);
      } catch (RuntimeException e) {
        log.warn("Could not delete the original of rejected photo {}", id, e);
      }
    }
  }
}
