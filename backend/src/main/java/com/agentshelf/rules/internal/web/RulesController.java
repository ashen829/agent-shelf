package com.agentshelf.rules.internal.web;

import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.rules.PriceTier;
import com.agentshelf.rules.internal.application.TierService;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/rules", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Rules", description = "The supplier's business rules: quantity prices")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class RulesController {

  private final TierService tiers;
  private final IdentityApi identity;

  RulesController(TierService tiers, IdentityApi identity) {
    this.tiers = tiers;
    this.identity = identity;
  }

  @Operation(operationId = "getProductTiers", summary = "A product's quantity prices")
  @ApiResponse(responseCode = "200", description = "The quantity prices, maybe none")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/products/{id}/tiers")
  TiersResponse get(@PathVariable UUID id) {
    return TiersResponse.from(id, tiers.get(user(), id));
  }

  @Operation(
      operationId = "saveProductTiers",
      summary = "Save a product's quantity prices (the whole list; an empty list removes them)")
  @ApiResponse(responseCode = "200", description = "Saved")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "409",
      description = "Someone saved these prices first",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description =
          "A quantity price breaks a rule, for example it is not lower than the base price",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PutMapping("/products/{id}/tiers")
  TiersResponse save(@PathVariable UUID id, @Valid @RequestBody SaveTiersRequest body) {
    CurrentUser user = user();
    return TiersResponse.from(id, tiers.save(user, id, body.version(), toTiers(body.tiers())));
  }

  @Operation(
      operationId = "previewPrices",
      summary = "What these quantities would cost, with quantity prices that are not saved yet")
  @ApiResponse(responseCode = "200", description = "The price of each quantity")
  @ApiResponse(
      responseCode = "404",
      description = "No such product for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "A quantity price breaks a rule",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/price-preview")
  PreviewResponse preview(@Valid @RequestBody PreviewRequest body) {
    List<PriceTier> tried = body.tiers() == null ? null : toTiers(body.tiers());
    return PreviewResponse.from(tiers.preview(user(), body.productId(), tried, body.quantities()));
  }

  @Operation(
      operationId = "listProductsWithTiers",
      summary = "Which of these products (at most 100) have quantity prices")
  @ApiResponse(responseCode = "200", description = "The products that have some")
  @GetMapping("/tiers")
  TierSummaryResponse summary(
      @RequestParam @NotNull @Size(max = 100) List<@NotNull UUID> productIds) {
    return new TierSummaryResponse(tiers.withTiers(user(), productIds));
  }

  private List<PriceTier> toTiers(List<TierRequest> requests) {
    CurrencyCode currency = identity.currentSupplierCurrency();
    return requests.stream().map(r -> r.toTier(currency)).toList();
  }

  private CurrentUser user() {
    return identity.currentUser();
  }
}
