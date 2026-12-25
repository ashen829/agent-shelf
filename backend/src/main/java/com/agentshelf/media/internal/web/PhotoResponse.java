package com.agentshelf.media.internal.web;

import com.agentshelf.media.internal.domain.MediaItem;
import com.agentshelf.media.internal.domain.MediaKind;
import com.agentshelf.media.internal.domain.MediaStatus;
import com.agentshelf.media.internal.domain.VideoLink;
import com.agentshelf.media.internal.storage.MediaProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One product photo or video link. A photo's links exist once it is processed ({@code READY}); a
 * video is ready at once and has only its link.
 */
record PhotoResponse(
    UUID id,
    MediaKind kind,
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
    @Schema(nullable = true, description = "VIDEO only") VideoLink.@Nullable Provider videoProvider,
    @Schema(
            nullable = true,
            description = "VIDEO only: the link to the video, rebuilt by the server")
        @Nullable String videoUrl,
    int position,
    long version,
    Instant createdAt) {

  static PhotoResponse from(MediaItem item, MediaProperties properties) {
    boolean ready = item.status() == MediaStatus.READY;
    String large = item.largeKey();
    String thumbnail = item.thumbnailKey();
    VideoLink video = item.video().orElse(null);
    return new PhotoResponse(
        item.id(),
        item.kind(),
        item.status(),
        item.rejectionReason(),
        ready && large != null ? properties.publicUrl(large) : null,
        ready && thumbnail != null ? properties.publicUrl(thumbnail) : null,
        item.width(),
        item.height(),
        item.altText(),
        video == null ? null : video.provider(),
        video == null ? null : video.url(),
        item.position(),
        item.version(),
        item.createdAt());
  }
}
