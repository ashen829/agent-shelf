package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.internal.application.BuyerSupervision;
import com.agentshelf.identity.internal.domain.BuyerStatus;
import com.agentshelf.identity.internal.web.AdminBuyerDtos.AdminBuyerPage;
import com.agentshelf.identity.internal.web.AdminBuyerDtos.AdminBuyerResponse;
import com.agentshelf.identity.internal.web.AdminBuyerDtos.BuyerDecisionRequest;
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
@RequestMapping(path = "/api/v1/admin/buyers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Admin buyers", description = "Platform admins look up and suspend buyers (ADR 0029)")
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
class AdminBuyerController {

  private final BuyerSupervision buyers;
  private final IdentityApi identity;

  AdminBuyerController(BuyerSupervision buyers, IdentityApi identity) {
    this.buyers = buyers;
    this.identity = identity;
  }

  @Operation(operationId = "listBuyers", summary = "One page of buyers, newest first")
  @ApiResponse(responseCode = "200", description = "A page of buyers")
  @GetMapping
  AdminBuyerPage list(
      @RequestParam(required = false) @Nullable BuyerStatus status,
      @RequestParam(required = false) @Size(max = 100) @Nullable String search,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
    identity.currentAdmin();
    return AdminBuyerPage.from(buyers.page(status, search, page, size));
  }

  @Operation(
      operationId = "suspendBuyer",
      summary = "Stop a buyer: no sign-in and no assistants until staff lift it")
  @ApiResponse(responseCode = "200", description = "The buyer now")
  @ApiResponse(
      responseCode = "404",
      description = "No such buyer",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The buyer changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "Already suspended",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/suspend")
  AdminBuyerResponse suspend(@PathVariable UUID id, @Valid @RequestBody BuyerDecisionRequest body) {
    return AdminBuyerResponse.from(
        buyers.suspend(identity.currentAdmin(), id, body.version(), body.reason().strip()));
  }

  @Operation(operationId = "liftBuyerSuspension", summary = "Let a suspended buyer back in")
  @ApiResponse(responseCode = "200", description = "The buyer now")
  @ApiResponse(
      responseCode = "404",
      description = "No such buyer",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The buyer changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "Not suspended",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/lift")
  AdminBuyerResponse lift(@PathVariable UUID id, @Valid @RequestBody BuyerDecisionRequest body) {
    return AdminBuyerResponse.from(
        buyers.lift(identity.currentAdmin(), id, body.version(), body.reason().strip()));
  }
}
