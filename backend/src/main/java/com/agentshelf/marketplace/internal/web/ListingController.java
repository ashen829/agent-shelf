package com.agentshelf.marketplace.internal.web;

import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.internal.application.ListingService;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/listing", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Listing", description = "The supplier's public listing in the marketplace")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class ListingController {

  private final ListingService listings;
  private final IdentityApi identity;

  ListingController(ListingService listings, IdentityApi identity) {
    this.listings = listings;
    this.identity = identity;
  }

  @Operation(operationId = "getListing", summary = "The supplier's listing")
  @ApiResponse(
      responseCode = "200",
      description = "The listing, or a first suggestion if there is none yet")
  @GetMapping
  ListingResponse get() {
    return ListingResponse.from(listings.get(user()));
  }

  @Operation(operationId = "saveListing", summary = "Save the listing's profile and what it shows")
  @ApiResponse(responseCode = "200", description = "Saved")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Not the account owner",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone saved the listing first",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "A value is invalid, or the listing can't be changed now",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PutMapping
  ListingResponse save(@Valid @RequestBody ListingRequest body) {
    return ListingResponse.from(listings.save(user(), body.version(), body.toProfile()));
  }

  @Operation(
      operationId = "submitListing",
      summary = "Ask our staff to check the listing and make it public")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "403",
      description = "Not the account owner",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone changed the listing first",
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
  @PostMapping("/submit")
  ListingResponse submit(@Valid @RequestBody ListingVersionRequest body) {
    return ListingResponse.from(listings.submit(user(), body.version()));
  }

  @Operation(
      operationId = "withdrawListing",
      summary = "Take the listing back from review to change it")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "403",
      description = "Not the account owner",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone changed the listing first",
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
  @PostMapping("/withdraw")
  ListingResponse withdraw(@Valid @RequestBody ListingVersionRequest body) {
    return ListingResponse.from(listings.withdraw(user(), body.version()));
  }

  @Operation(operationId = "takeDownListing", summary = "Hide a public listing from buyers at once")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "403",
      description = "Not the account owner",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone changed the listing first",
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
  @PostMapping("/take-down")
  ListingResponse takeDown(@Valid @RequestBody ListingVersionRequest body) {
    return ListingResponse.from(listings.takeDown(user(), body.version()));
  }

  @Operation(
      operationId = "putBackListing",
      summary = "Make a listing public again after taking it down")
  @ApiResponse(responseCode = "200", description = "The listing now")
  @ApiResponse(
      responseCode = "403",
      description = "Not the account owner",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone changed the listing first",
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
  @PostMapping("/put-back")
  ListingResponse putBack(@Valid @RequestBody ListingVersionRequest body) {
    return ListingResponse.from(listings.putBack(user(), body.version()));
  }

  private CurrentUser user() {
    return identity.currentUser();
  }
}
