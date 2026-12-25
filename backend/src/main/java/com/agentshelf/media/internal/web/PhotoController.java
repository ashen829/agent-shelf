package com.agentshelf.media.internal.web;

import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.media.internal.application.PhotoService;
import com.agentshelf.media.internal.storage.MediaProperties;
import com.agentshelf.media.internal.web.PhotoDtos.CoverList;
import com.agentshelf.media.internal.web.PhotoDtos.CoverResponse;
import com.agentshelf.media.internal.web.PhotoDtos.PhotoOrderRequest;
import com.agentshelf.media.internal.web.PhotoDtos.PhotoPage;
import com.agentshelf.media.internal.web.PhotoDtos.PhotoSettingsResponse;
import com.agentshelf.media.internal.web.PhotoDtos.PhotoUpdateRequest;
import com.agentshelf.media.internal.web.PhotoDtos.SkuPhotoResponse;
import com.agentshelf.media.internal.web.PhotoDtos.VideoRequest;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Photos", description = "The signed-in supplier's product photos (ADR 0021)")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class PhotoController {

  private final PhotoService photos;
  private final MediaProperties properties;
  private final IdentityApi identity;

  PhotoController(PhotoService photos, MediaProperties properties, IdentityApi identity) {
    this.photos = photos;
    this.properties = properties;
    this.identity = identity;
  }

  @Operation(
      operationId = "getPhotoSettings",
      summary = "Whether photos are on, the limits, and the storage the supplier uses")
  @ApiResponse(responseCode = "200", description = "The settings")
  @GetMapping("/photo-settings")
  PhotoSettingsResponse settings() {
    return PhotoSettingsResponse.from(photos.settings(user()));
  }

  @Operation(operationId = "listPhotos", summary = "One page of a product's photos, in order")
  @ApiResponse(responseCode = "200", description = "A page of photos")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier, or photos are switched off",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/products/{productId}/photos")
  PhotoPage list(
      @PathVariable UUID productId,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
    return PhotoPage.from(photos.list(user(), productId, page, size).map(this::response));
  }

  @Operation(
      operationId = "uploadPhoto",
      summary = "Add a photo: stored privately and processed in the background")
  @ApiResponse(responseCode = "202", description = "Stored; processing follows (status UPLOADED)")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier, or photos are switched off",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "413",
      description = "File larger than 10 MB",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "Not a JPEG, PNG or WebP image, or a photo or storage limit is reached",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "Too many uploads in a minute",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping(
      path = "/products/{productId}/photos",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  PhotoResponse upload(@PathVariable UUID productId, @RequestPart("file") MultipartFile file) {
    // The file name and the browser's content type are never used: the bytes decide.
    return response(photos.upload(user(), productId, bytes(file)));
  }

  @Operation(
      operationId = "uploadPhotoBySku",
      summary =
          "Add a photo to the product its file is named after: SKU.jpg, SKU_2.jpg or SKU (2).jpg")
  @ApiResponse(responseCode = "202", description = "Stored for the matched product")
  @ApiResponse(
      responseCode = "404",
      description = "Photos are switched off",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "413",
      description = "File larger than 10 MB",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description =
          "No product has the SKU, not a JPEG, PNG or WebP image, or a photo or storage limit is"
              + " reached",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "Too many uploads in a minute",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping(path = "/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.ACCEPTED)
  SkuPhotoResponse uploadBySku(@RequestPart("file") MultipartFile file) {
    // Only the file's name is used, to find the product; the bytes decide the type.
    PhotoService.Matched matched =
        photos.uploadBySku(user(), file.getOriginalFilename(), bytes(file));
    return new SkuPhotoResponse(matched.productId(), matched.sku(), response(matched.item()));
  }

  @Operation(operationId = "addVideo", summary = "Add a link to a YouTube or Vimeo video")
  @ApiResponse(responseCode = "201", description = "Added, shown at once")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier, or photos are switched off",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description =
          "Not a YouTube or Vimeo video link, already on the product, or the limit is reached",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/products/{productId}/videos")
  @ResponseStatus(HttpStatus.CREATED)
  PhotoResponse addVideo(@PathVariable UUID productId, @Valid @RequestBody VideoRequest body) {
    return response(photos.addVideo(user(), productId, body.url()));
  }

  @Operation(
      operationId = "listCovers",
      summary = "The first ready photo of each of these products (at most 100)")
  @ApiResponse(responseCode = "200", description = "Covers; products without a photo are left out")
  @ApiResponse(
      responseCode = "404",
      description = "Photos are switched off",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/photos/covers")
  CoverList covers(@RequestParam @NotEmpty @Size(max = 100) List<UUID> productIds) {
    return new CoverList(
        photos.covers(user(), productIds).stream()
            .flatMap(item -> {
              String key = item.thumbnailKey();
              String url = key == null ? null : properties.publicUrl(key);
              return url == null
                  ? Stream.<CoverResponse>empty()
                  : Stream.of(new CoverResponse(item.productId(), url, item.altText()));
            })
            .toList());
  }

  @Operation(operationId = "orderPhotos", summary = "Put a product's photos in a new order")
  @ApiResponse(responseCode = "200", description = "The photos in their new order")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier, or photos are switched off",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The photos changed since they were loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PutMapping("/products/{productId}/photos/order")
  PhotoPage order(@PathVariable UUID productId, @Valid @RequestBody PhotoOrderRequest body) {
    List<PhotoResponse> ordered =
        photos.reorder(user(), productId, body.ids()).stream().map(this::response).toList();
    return PhotoPage.from(new PageImpl<>(ordered));
  }

  @Operation(operationId = "updatePhoto", summary = "Change a photo's alt text")
  @ApiResponse(responseCode = "200", description = "Saved")
  @ApiResponse(
      responseCode = "404",
      description = "No such photo for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone else changed this photo first",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PatchMapping("/photos/{id}")
  PhotoResponse update(@PathVariable UUID id, @Valid @RequestBody PhotoUpdateRequest body) {
    return response(photos.describe(user(), id, body.version(), body.altText()));
  }

  @Operation(operationId = "deletePhoto", summary = "Delete a photo (its files follow shortly)")
  @ApiResponse(responseCode = "204", description = "Deleted")
  @ApiResponse(
      responseCode = "404",
      description = "No such photo for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @DeleteMapping("/photos/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID id) {
    photos.delete(user(), id);
  }

  private PhotoResponse response(com.agentshelf.media.internal.domain.MediaItem item) {
    return PhotoResponse.from(item, properties);
  }

  private CurrentUser user() {
    return identity.currentUser();
  }

  private static byte[] bytes(MultipartFile file) {
    try {
      return file.getBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
