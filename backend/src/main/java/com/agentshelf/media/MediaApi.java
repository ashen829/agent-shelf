package com.agentshelf.media;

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
 * Public API of the media module: what buyers may see. Only ready items, always for one supplier.
 * Empty while photos are switched off.
 */
@Component
public class MediaApi {

  private final MediaItemRepository items;
  private final MediaProperties properties;

  MediaApi(MediaItemRepository items, MediaProperties properties) {
    this.items = items;
    this.properties = properties;
  }

  /** The thumbnail link of each product's first photo. Products without a photo are missing. */
  @Transactional(readOnly = true)
  public Map<UUID, String> thumbnails(UUID supplierId, Collection<UUID> productIds) {
    Map<UUID, String> links = new HashMap<>();
    if (!properties.enabled() || productIds.isEmpty()) {
      return links;
    }
    for (MediaItem item : items.findCovers(supplierId, productIds)) {
      String key = item.thumbnailKey();
      String url = key == null ? null : properties.publicUrl(key);
      if (url != null) {
        links.put(item.productId(), url);
      }
    }
    return links;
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
}
