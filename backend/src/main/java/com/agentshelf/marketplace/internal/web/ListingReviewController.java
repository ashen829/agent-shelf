package com.agentshelf.marketplace.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.internal.application.ListingReviewService;
import com.agentshelf.marketplace.internal.application.ReviewFilter;
import com.agentshelf.marketplace.internal.web.ReviewDtos.ApproveListingRequest;
import com.agentshelf.marketplace.internal.web.ReviewDtos.ListingDecisionRequest;
import com.agentshelf.marketplace.internal.web.ReviewDtos.ReviewPage;
import com.agentshelf.marketplace.internal.web.ReviewDtos.ReviewProductPage;
import com.agentshelf.marketplace.internal.web.ReviewDtos.ReviewResponse;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Every method asks for the current admin first: it fails for anyone else. */
@RestController
@RequestMapping(path = "/api/v1/admin/listings", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Listing reviews", description = "Platform admins check suppliers (ADR 0029)")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "403",
    description = "Not a platform admin",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class ListingReviewController {

  private final ListingReviewService reviews;
  private final IdentityApi identity;

  ListingReviewController(ListingReviewService reviews, IdentityApi identity) {
    this.reviews = reviews;
    this.identity = identity;
  }

  @Operation(
      operationId = "listListingReviews",
      summary = "One page of listings, the longest waiting first")
  @ApiResponse(responseCode = "200", description = "A page of listings")
  @GetMapping
  ReviewPage list(
      @RequestParam(defaultValue = "WAITING") ReviewFilter filter,
      @RequestParam(required = false) @Size(max = 100) @Nullable String name,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
    identity.currentAdmin();
    return ReviewPage.from(reviews.page(filter, name, page, size));
  }

  @Operation(operationId = "getListingReview", summary = "One listing with what staff check")
  @ApiResponse(responseCode = "200", description = "The listing")
  @ApiResponse(
      responseCode = "404",
      description = "No such listing",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/{id}")
  ReviewResponse get(@PathVariable UUID id) {
    identity.currentAdmin();
    return ReviewResponse.from(reviews.get(id));
  }

  @Operation(
      operationId = "listReviewProducts",
      summary = "The listing's products as the public may see them, by SKU")
  @ApiResponse(responseCode = "200", description = "A page of products")
  @ApiResponse(
      responseCode = "404",
      description = "No such listing",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/{id}/products")
  ReviewProductPage products(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
    identity.currentAdmin();
    return ReviewProductPage.from(reviews.products(id, page, size));
  }

  @Operation(
      operationId = "approveListing",
      summary = "Accept the company: public now, or its changed details are")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "404",
      description = "No such listing",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The listing changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The listing is not in a state that allows this",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/approve")
  ReviewResponse approve(@PathVariable UUID id, @Valid @RequestBody ApproveListingRequest body) {
    return ReviewResponse.from(reviews.approve(identity.currentAdmin(), id, body.version()));
  }

  @Operation(
      operationId = "sendBackListing",
      summary = "Don't accept it, and tell the supplier why")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "404",
      description = "No such listing",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The listing changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The listing is not in a state that allows this",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/send-back")
  ReviewResponse sendBack(@PathVariable UUID id, @Valid @RequestBody ListingDecisionRequest body) {
    return ReviewResponse.from(
        reviews.sendBack(identity.currentAdmin(), id, body.version(), body.reason().strip()));
  }

  @Operation(operationId = "suspendListing", summary = "Take a listing down until staff lift it")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "404",
      description = "No such listing",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The listing changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The listing is not in a state that allows this",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/suspend")
  ReviewResponse suspend(@PathVariable UUID id, @Valid @RequestBody ListingDecisionRequest body) {
    return ReviewResponse.from(
        reviews.suspend(identity.currentAdmin(), id, body.version(), body.reason().strip()));
  }

  @Operation(
      operationId = "liftListingSuspension",
      summary = "End a suspension; the supplier can then put the listing back")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "404",
      description = "No such listing",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The listing changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The listing is not in a state that allows this",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/lift")
  ReviewResponse lift(@PathVariable UUID id, @Valid @RequestBody ListingDecisionRequest body) {
    return ReviewResponse.from(
        reviews.lift(identity.currentAdmin(), id, body.version(), body.reason().strip()));
  }
}
