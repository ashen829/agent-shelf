package com.agentshelf.media.internal.web;

import com.agentshelf.media.internal.application.PhotoService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/** Requests and pages of the photo API. */
final class PhotoDtos {

  private PhotoDtos() {}

  record PhotoPage(List<PhotoResponse> items, int page, int size, long totalItems, int totalPages) {
    static PhotoPage from(Page<PhotoResponse> page) {
      return new PhotoPage(
          page.getContent(),
          page.getNumber(),
          page.getSize(),
          page.getTotalElements(),
          page.getTotalPages());
    }
  }

  record PhotoOrderRequest(
      @Schema(description = "Every photo of the product, in the new order")
          @NotNull
          @Size(max = 100)
          List<@NotNull UUID> ids) {}

  record PhotoUpdateRequest(
      @Schema(nullable = true, description = "Describes the photo for people who can't see it")
          @Nullable
          @Size(max = 250)
          String altText,
      @NotNull Long version) {}

  record VideoRequest(
      @Schema(description = "A link to a YouTube or Vimeo video") @NotNull @Size(max = 500)
          String url) {}

  /** A photo uploaded by SKU, and the product its file name matched. */
  record SkuPhotoResponse(UUID productId, String sku, PhotoResponse photo) {}

  /** A product's first ready photo, for lists. */
  record CoverResponse(
      UUID productId, String thumbnailUrl, @Schema(nullable = true) @Nullable String altText) {}

  record CoverList(List<CoverResponse> items) {}

  record PhotoSettingsResponse(
      boolean enabled,
      long maxFileBytes,
      int maxPhotosPerProduct,
      long quotaBytes,
      long usedBytes) {
    static PhotoSettingsResponse from(PhotoService.Settings s) {
      return new PhotoSettingsResponse(
          s.enabled(), s.maxFileBytes(), s.maxPhotosPerProduct(), s.quotaBytes(), s.usedBytes());
    }
  }
}
