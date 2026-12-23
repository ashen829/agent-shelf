package com.agentshelf.media.internal.web;

import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaStatus;
import com.agentshelf.media.internal.storage.MediaProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One product photo. Links exist once the photo is processed ({@code READY}). */
record PhotoResponse(
    UUID id,
    MediaStatus status,
    @Schema(nullable = true, description = "Why the photo was refused (REJECTED only)")
        @Nullable String rejectionReason,
    @Schema(nullable = true, description = "At most 2,000 pixels on the longest side")
        @Nullable String largeUrl,
    @Schema(nullable = true, description = "At most 400 pixels on the longest side")
        @Nullable String thumbnailUrl,
    @Schema(nullable = true) @Nullable Integer width,
    @Schema(nullable = true) @Nullable Integer height,
    @Schema(nullable = true) @Nullable String altText,
    int position,
    long version,
    Instant createdAt) {

  static PhotoResponse from(MediaItem item, MediaProperties properties) {
    boolean ready = item.status() == MediaStatus.READY;
    String large = item.largeKey();
    String thumbnail = item.thumbnailKey();
    return new PhotoResponse(
        item.id(),
        item.status(),
        item.rejectionReason(),
        ready && large != null ? properties.publicUrl(large) : null,
        ready && thumbnail != null ? properties.publicUrl(thumbnail) : null,
        item.width(),
        item.height(),
        item.altText(),
        item.position(),
        item.version(),
        item.createdAt());
  }
}
