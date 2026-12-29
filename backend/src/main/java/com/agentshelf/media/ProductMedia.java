package com.agentshelf.media;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** The ready photos and the video links of one product, in the supplier's order. */
public record ProductMedia(List<Photo> photos, List<Video> videos) {

  public static final ProductMedia NONE = new ProductMedia(List.of(), List.of());

  public ProductMedia {
    photos = List.copyOf(photos);
    videos = List.copyOf(videos);
  }

  /** Links on the storage's own origin: at most 2,000 and 400 pixels on the longest side. */
  public record Photo(String url, String thumbnailUrl, @Nullable String altText) {}

  /** A YouTube or Vimeo link the server built itself. */
  public record Video(String url, @Nullable String description) {}
}
