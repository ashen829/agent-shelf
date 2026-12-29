package com.agentshelf.media;

import com.agentshelf.media.internal.application.LogoService;
import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaStatus;
import com.agentshelf.media.internal.persistence.MediaItemRepository;
import com.agentshelf.media.internal.storage.MediaProperties;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the media module: what buyers may see, and the supplier's logo. Always for one
 * supplier. Empty while photos are switched off.
 */
@Component
public class MediaApi {

  private final MediaItemRepository items;
  private final MediaProperties properties;
  private final LogoService logos;

  MediaApi(MediaItemRepository items, MediaProperties properties, LogoService logos) {
    this.items = items;
    this.properties = properties;
    this.logos = logos;
  }

  /** The thumbnail link of each product's first photo. Products without a photo are missing. */
  @Transactional(readOnly = true)
  public Map<UUID, String> thumbnails(UUID supplierId, Collection<UUID> productIds) {
    return thumbnails(List.of(supplierId), productIds);
  }

  /** The same for products of several suppliers. */
  @Transactional(readOnly = true)
  public Map<UUID, String> thumbnails(Collection<UUID> supplierIds, Collection<UUID> productIds) {
    Map<UUID, String> links = new HashMap<>();
    if (!properties.enabled() || supplierIds.isEmpty() || productIds.isEmpty()) {
      return links;
    }
    for (MediaItem item : items.findCovers(supplierIds, productIds)) {
      String key = item.thumbnailKey();
      String url = key == null ? null : properties.publicUrl(key);
      if (url != null) {
        links.put(item.productId(), url);
      }
    }
    return links;
  }

  /**
   * The thumbnail links of products with a photo, by product: of each supplier those with the
   * latest photos.
   */
  @Transactional(readOnly = true)
  public Map<UUID, String> latestThumbnails(Collection<UUID> supplierIds, int perSupplier) {
    if (!properties.enabled() || supplierIds.isEmpty()) {
      return Map.of();
    }
    return thumbnails(supplierIds, items.withLatestPhotos(supplierIds, perSupplier));
  }

  /** Every ready photo and video of one product. */
  @Transactional(readOnly = true)
  public ProductMedia ofProduct(UUID supplierId, UUID productId) {
    if (!properties.enabled()) {
      return ProductMedia.NONE;
    }
    List<ProductMedia.Photo> photos = new ArrayList<>();
    List<ProductMedia.Video> videos = new ArrayList<>();
    for (MediaItem item : items.findAllShown(supplierId, productId)) {
      if (item.status() != MediaStatus.READY) {
        continue;
      }
      item.video().ifPresent(v -> videos.add(new ProductMedia.Video(v.url(), item.altText())));
      String large = item.largeKey();
      String thumbnail = item.thumbnailKey();
      if (large != null && thumbnail != null) {
        String url = properties.publicUrl(large);
        String thumbnailUrl = properties.publicUrl(thumbnail);
        if (url != null && thumbnailUrl != null) {
          photos.add(new ProductMedia.Photo(url, thumbnailUrl, item.altText()));
        }
      }
    }
    return new ProductMedia(photos, videos);
  }

  /** Whether images can be uploaded at all. */
  public boolean enabled() {
    return properties.enabled();
  }

  /** The logo each supplier shows now. Suppliers without one are missing. */
  @Transactional(readOnly = true)
  public Map<UUID, String> logos(Collection<UUID> supplierIds) {
    Map<UUID, String> links = new HashMap<>();
    if (!properties.enabled() || supplierIds.isEmpty()) {
      return links;
    }
    for (MediaItem item : items.findShownLogos(supplierIds)) {
      String key = item.thumbnailKey();
      String url = key == null ? null : properties.publicUrl(key);
      if (url != null) {
        links.put(item.supplierId(), url);
      }
    }
    return links;
  }

  public SupplierLogo logo(UUID supplierId) {
    return logos.of(supplierId);
  }

  /**
   * Checks and stores a new logo; it is shown once processed. The caller decides who may do this.
   */
  public SupplierLogo uploadLogo(UUID supplierId, byte[] content) {
    return logos.upload(supplierId, content);
  }

  public void removeLogo(UUID supplierId) {
    logos.remove(supplierId);
  }
}
