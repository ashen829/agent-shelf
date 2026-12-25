package com.agentshelf.media.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.media.internal.domain.ImageFormat;
import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.VideoLink;
import com.agentshelf.media.internal.persistence.MediaItemRepository;
import com.agentshelf.media.internal.persistence.UploadWindows;
import com.agentshelf.media.internal.storage.FileStorage;
import com.agentshelf.media.internal.storage.MediaProperties;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import com.agentshelf.shared.TooManyRequestsException;
import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * A supplier's product photos (ADR 0021). Uploads are checked here (type by their bytes, size,
 * limits), stored privately, and processed in the background. Every call is scoped to the signed-in
 * supplier.
 */
@Service
public class PhotoService {

  /** Largest file accepted, the same as the multipart limit. */
  public static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

  static final String NOT_FOUND = "Photo not found.";
  static final String PRODUCT_NOT_FOUND = "Product not found.";
  static final String SWITCHED_OFF = "Photos are not switched on.";

  /** Longer than any SKU the catalog accepts. */
  private static final int MAX_SKU = 100;

  /** {@code SKU_2} or {@code SKU (2)}: the second photo of a product. */
  private static final Pattern NUMBERED = Pattern.compile("(.+?)(?:_\\d{1,2}| \\(\\d{1,2}\\))");

  /** What the dashboard needs to know before an upload. */
  public record Settings(
      boolean enabled,
      long maxFileBytes,
      int maxPhotosPerProduct,
      long quotaBytes,
      long usedBytes) {}

  private final MediaItemRepository items;
  private final UploadWindows windows;
  private final FileStorage storage;
  private final MediaProperties properties;
  private final CatalogApi catalog;
  private final Scheduler scheduler;
  private final OneTimeTask<String> processPhotoTask;

  PhotoService(
      MediaItemRepository items,
      UploadWindows windows,
      FileStorage storage,
      MediaProperties properties,
      CatalogApi catalog,
      Scheduler scheduler,
      OneTimeTask<String> processPhotoTask) {
    this.items = items;
    this.windows = windows;
    this.storage = storage;
    this.properties = properties;
    this.catalog = catalog;
    this.scheduler = scheduler;
    this.processPhotoTask = processPhotoTask;
  }

  @Transactional(readOnly = true)
  public Settings settings(CurrentUser user) {
    return new Settings(
        properties.enabled(),
        MAX_FILE_BYTES,
        properties.maxPhotosPerProduct(),
        properties.quota().toBytes(),
        properties.enabled() ? items.storedBytes(user.supplierId()) : 0);
  }

  @Transactional(readOnly = true)
  public Page<MediaItem> list(CurrentUser user, UUID productId, int page, int size) {
    requireEnabled();
    requireProduct(user, productId);
    return items.findShown(user.supplierId(), productId, PageRequest.of(page, size));
  }

  /** Checks an upload, stores the original privately and queues its processing. */
  @Transactional
  public MediaItem upload(CurrentUser user, UUID productId, byte[] content) {
    requireEnabled();
    requireProduct(user, productId);
    Instant now = Instant.now();
    countUpload(user, now);
    return store(user, productId, content, now);
  }

  /**
   * As {@link #upload}, for the product whose SKU the file is named after: {@code CHAIR-1.jpg}, or
   * {@code CHAIR-1_2.jpg} and {@code CHAIR-1 (2).jpg} for more photos of it. The exact name wins.
   */
  @Transactional
  public Matched uploadBySku(CurrentUser user, @Nullable String fileName, byte[] content) {
    requireEnabled();
    Instant now = Instant.now();
    countUpload(user, now);
    List<String> candidates = skuCandidates(fileName);
    if (candidates.isEmpty()) {
      throw new DomainException("Name the file after the product's SKU, like SKU.jpg.", "file");
    }
    ProductSnapshot product =
        candidates.stream()
            .map(sku -> catalog.productBySku(user.supplierId(), sku))
            .flatMap(Optional::stream)
            .findFirst()
            .orElseThrow(() ->
                new DomainException(
                    "No product has the SKU " + candidates.getFirst() + ".", "file"));
    return new Matched(product.id(), product.sku(), store(user, product.id(), content, now));
  }

  /** A photo uploaded by SKU, and the product it went to. */
  public record Matched(UUID productId, String sku, MediaItem item) {}

  /** Adds a link to a YouTube or Vimeo video. Nothing is fetched: the link is only checked. */
  @Transactional
  public MediaItem addVideo(CurrentUser user, UUID productId, @Nullable String url) {
    requireEnabled();
    requireProduct(user, productId);
    VideoLink video =
        VideoLink.parse(url)
            .orElseThrow(() ->
                new DomainException(
                    "Paste a link to a YouTube or Vimeo video, like"
                        + " https://www.youtube.com/watch?v=… or https://vimeo.com/….",
                    "url"));
    List<MediaItem> shown = items.findAllShown(user.supplierId(), productId);
    if (shown.stream().anyMatch(item -> item.video().filter(video::equals).isPresent())) {
      throw new DomainException("This video is already on the product.", "url");
    }
    requireRoom(shown.size(), "url");
    return items.saveAndFlush(
        new MediaItem(
            user.supplierId(),
            productId,
            video,
            items.lastPosition(user.supplierId(), productId) + 1,
            Instant.now()));
  }

  /** The first ready photo of each of these products; products without one are left out. */
  @Transactional(readOnly = true)
  public List<MediaItem> covers(CurrentUser user, Collection<UUID> productIds) {
    requireEnabled();
    return productIds.isEmpty() ? List.of() : items.findCovers(user.supplierId(), productIds);
  }

  private void countUpload(CurrentUser user, Instant now) {
    if (windows.count(user.supplierId(), now) > properties.uploadsPerMinute()) {
      long wait =
          ChronoUnit.SECONDS.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusSeconds(60));
      throw new TooManyRequestsException("Too many uploads at once. Try again in a minute.", wait);
    }
  }

  private MediaItem store(CurrentUser user, UUID productId, byte[] content, Instant now) {
    if (content.length == 0) {
      throw new DomainException("The file is empty.", "file");
    }
    if (content.length > MAX_FILE_BYTES) {
      throw new DomainException("A photo can be at most 10 MB.", "file");
    }
    ImageFormat format =
        ImageFormat.sniff(content)
            .orElseThrow(
                () -> new DomainException("This file is not a JPEG, PNG or WebP image.", "file"));
    requireRoom(items.findAllShown(user.supplierId(), productId).size(), "file");
    if (items.storedBytes(user.supplierId()) + content.length > properties.quota().toBytes()) {
      throw new DomainException(
          "Your photo storage is full. Delete photos you no longer need to make room.", "file");
    }
    String key = "originals/" + user.supplierId() + "/" + randomKey();
    MediaItem item =
        items.saveAndFlush(
            new MediaItem(
                user.supplierId(),
                productId,
                format,
                key,
                content.length,
                sha256(content),
                items.lastPosition(user.supplierId(), productId) + 1,
                now));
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

  /**
   * Puts the product's photos in this order. The list must hold exactly the photos the product has
   * now; otherwise someone changed them since they were loaded.
   */
  @Transactional
  public List<MediaItem> reorder(CurrentUser user, UUID productId, List<UUID> ids) {
    requireEnabled();
    requireProduct(user, productId);
    List<MediaItem> shown = items.findAllShown(user.supplierId(), productId);
    Set<UUID> current = new HashSet<>();
    shown.forEach(item -> current.add(item.id()));
    if (ids.size() != shown.size() || !current.equals(new HashSet<>(ids))) {
      throw new ConflictException(
          "The photos of this product changed since you loaded them. Reload and try again.");
    }
    for (MediaItem item : shown) {
      item.moveTo(ids.indexOf(item.id()));
    }
    items.flush();
    return items.findAllShown(user.supplierId(), productId);
  }

  @Transactional
  public MediaItem describe(
      CurrentUser user, UUID id, long expectedVersion, @Nullable String altText) {
    requireEnabled();
    MediaItem item = find(user, id);
    if (item.version() != expectedVersion) {
      throw new OptimisticLockingFailureException("Stale photo version");
    }
    item.describe(altText);
    return items.saveAndFlush(item);
  }

  /** Hidden at once; the clean-up job deletes the files. */
  @Transactional
  public void delete(CurrentUser user, UUID id) {
    requireEnabled();
    find(user, id).delete();
  }

  private MediaItem find(CurrentUser user, UUID id) {
    MediaItem item =
        items
            .findByIdAndSupplierId(id, user.supplierId())
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    if (item.status() == com.agentshelf.media.internal.domain.MediaStatus.DELETED) {
      throw new NotFoundException(NOT_FOUND);
    }
    return item;
  }

  private void requireRoom(int shown, String field) {
    if (shown >= properties.maxPhotosPerProduct()) {
      throw new DomainException(
          "A product can have at most "
              + properties.maxPhotosPerProduct()
              + " photos and videos together.",
          field);
    }
  }

  /**
   * SKUs a file name may stand for, the most exact first. Folders and the extension are dropped.
   */
  static List<String> skuCandidates(@Nullable String fileName) {
    if (fileName == null) {
      return List.of();
    }
    String name =
        fileName.substring(Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1);
    int dot = name.lastIndexOf('.');
    String stem = (dot > 0 ? name.substring(0, dot) : name).strip();
    if (stem.isEmpty() || stem.length() > MAX_SKU) {
      return List.of();
    }
    List<String> candidates = new ArrayList<>(List.of(stem));
    Matcher numbered = NUMBERED.matcher(stem);
    if (numbered.matches()) {
      candidates.add(numbered.group(1).strip());
    }
    return candidates;
  }

  private void requireProduct(CurrentUser user, UUID productId) {
    if (catalog.products(user.supplierId(), List.of(productId)).isEmpty()) {
      throw new NotFoundException(PRODUCT_NOT_FOUND);
    }
  }

  private void requireEnabled() {
    if (!properties.enabled()) {
      throw new NotFoundException(SWITCHED_OFF);
    }
  }

  /** 128 random bits: storage keys can't be guessed from each other. */
  static String randomKey() {
    return UUID.randomUUID().toString().replace("-", "");
  }

  private static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
