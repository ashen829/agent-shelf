package com.agentshelf.media.internal.application;

import com.agentshelf.media.SupplierLogo;
import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaStatus;
import com.agentshelf.media.internal.persistence.MediaItemRepository;
import com.agentshelf.media.internal.storage.MediaProperties;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A supplier's logo, stored and processed like a photo. The old one is shown until the new one is
 * ready, so a file that can't be used never leaves a supplier without a logo.
 */
@Service
public class LogoService {

  private final MediaItemRepository items;
  private final Uploads uploads;
  private final MediaProperties properties;

  LogoService(MediaItemRepository items, Uploads uploads, MediaProperties properties) {
    this.items = items;
    this.uploads = uploads;
    this.properties = properties;
  }

  @Transactional(readOnly = true)
  public SupplierLogo of(UUID supplierId) {
    if (!properties.enabled()) {
      return SupplierLogo.NONE;
    }
    List<MediaItem> logos = items.findLogos(supplierId);
    if (logos.isEmpty()) {
      return SupplierLogo.NONE;
    }
    String url =
        logos.stream()
            .filter(logo -> logo.status() == MediaStatus.READY)
            .findFirst()
            .map(MediaItem::thumbnailKey)
            .map(properties::publicUrl)
            .orElse(null);
    MediaItem newest = logos.getFirst();
    return new SupplierLogo(url, newest.status() == MediaStatus.UPLOADED, newest.rejectionReason());
  }

  /** Takes a new logo. An earlier upload that isn't shown gives way to it. */
  @Transactional
  public SupplierLogo upload(UUID supplierId, byte[] content) {
    requireEnabled();
    Instant now = Instant.now();
    uploads.count(supplierId, now);
    uploads.store(
        supplierId,
        content,
        now,
        file -> {
          items.findLogos(supplierId).stream()
              .filter(logo -> logo.status() != MediaStatus.READY)
              .forEach(MediaItem::delete);
          return MediaItem.logo(
              supplierId, file.format(), file.key(), file.bytes(), file.sha256(), now);
        });
    return of(supplierId);
  }

  /** Hidden at once; the clean-up job deletes the files. */
  @Transactional
  public void remove(UUID supplierId) {
    requireEnabled();
    items.findLogos(supplierId).forEach(MediaItem::delete);
  }

  private void requireEnabled() {
    if (!properties.enabled()) {
      throw new NotFoundException(PhotoService.SWITCHED_OFF);
    }
  }
}
