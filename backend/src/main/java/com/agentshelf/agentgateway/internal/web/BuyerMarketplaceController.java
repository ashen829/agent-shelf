package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.application.BuyerWebsiteService;
import com.agentshelf.agentgateway.internal.application.MarketplaceCatalogService;
import com.agentshelf.agentgateway.internal.application.SearchRequest;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.AcceptOfferRequest;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BasketRequest;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerBasketResult;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerCategories;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerPrice;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerProduct;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerProductPage;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerQuote;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerQuoteMessage;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerQuoteMessagePage;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerQuotePage;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerRepeat;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerSavedPage;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.DeclineOfferRequest;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.ItemRequest;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.MessageRequest;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.ReportRequest;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.SavedProducts;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Every method asks for the signed-in buyer first: it fails for anyone else. */
@RestController
@RequestMapping(path = "/api/v1/buyer/marketplace", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(
    name = "Buyer marketplace",
    description = "Searching listed suppliers and asking for quotes on the website (ADR 0032)")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in as a buyer",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "404",
    description = "Not found, or the marketplace is not open",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "422",
    description = "Refused by a rule; the detail says why",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "429",
    description = "Too many calls by this buyer; see the Retry-After header",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class BuyerMarketplaceController {

  private final BuyerWebsiteService marketplace;
  private final IdentityApi identity;

  BuyerMarketplaceController(BuyerWebsiteService marketplace, IdentityApi identity) {
    this.marketplace = marketplace;
    this.identity = identity;
  }

  @InitBinder
  void keepCommas(WebDataBinder binder) {
    DetailFilters.keepCommas(binder);
  }

  @Operation(
      operationId = "searchMarketplace",
      summary = "Products of listed suppliers, in the published order. Needs words or a category")
  @ApiResponse(responseCode = "200", description = "A page of products")
  @GetMapping("/products")
  BuyerProductPage search(
      @RequestParam(required = false) @Nullable String q,
      @RequestParam(required = false) @Nullable String category,
      @RequestParam(required = false) @Nullable String maxPrice,
      @RequestParam(required = false) @Nullable String currency,
      @RequestParam(required = false) @Nullable UUID supplierId,
      @Parameter(description = DetailFilters.DESCRIPTION) @RequestParam(required = false)
          String @Nullable [] f,
      @RequestParam(defaultValue = "0") @Min(0) @Max(MarketplaceCatalogService.MAX_PAGE) int page) {
    return BuyerProductPage.of(
        marketplace.search(
            buyer(),
            new SearchRequest(
                q,
                category,
                maxPrice,
                currency,
                DetailFilters.parse(f),
                null,
                null,
                null,
                supplierId == null ? null : supplierId.toString(),
                page,
                null)));
  }

  @Operation(
      operationId = "suggestInMarketplace",
      summary = "Names that continue what the buyer types; none before the second letter")
  @ApiResponse(responseCode = "200", description = "A few categories and product names, or none")
  @GetMapping("/suggestions")
  SuggestionsResponse suggest(
      @RequestParam(required = false) @Nullable String q,
      @Parameter(description = "Only names of this supplier") @RequestParam(required = false)
          @Nullable UUID supplierId) {
    return SuggestionsResponse.of(
        marketplace.suggest(buyer(), q, supplierId == null ? null : supplierId.toString()));
  }

  @Operation(operationId = "listMarketplaceCategories", summary = "Categories to search in")
  @ApiResponse(responseCode = "200", description = "The categories with the most products, by name")
  @GetMapping("/categories")
  BuyerCategories categories() {
    return BuyerCategories.of(marketplace.categories(buyer()));
  }

  @Operation(
      operationId = "getMarketplaceFilters",
      summary = "What the products of a category can be narrowed by")
  @ApiResponse(responseCode = "200", description = "Filters, those of most products first")
  @GetMapping("/filters")
  DetailFilters.Found filters(
      @RequestParam String category, @RequestParam(required = false) @Nullable UUID supplierId) {
    return DetailFilters.Found.of(
        marketplace.filters(buyer(), category, supplierId == null ? null : supplierId.toString()));
  }

  @Operation(
      operationId = "getMarketplaceProduct",
      summary = "One product, as its supplier shows it")
  @ApiResponse(responseCode = "200", description = "The product")
  @GetMapping("/products/{id}")
  BuyerProduct product(@PathVariable UUID id) {
    return BuyerProduct.of(marketplace.product(buyer(), id));
  }

  @Operation(
      operationId = "getMarketplacePrice",
      summary = "What a quantity costs, if the supplier shows prices")
  @ApiResponse(responseCode = "200", description = "The price")
  @GetMapping("/products/{id}/price")
  BuyerPrice price(
      @PathVariable UUID id,
      @RequestParam @Min(1) @Max(PriceCalculator.MAX_QUANTITY) int quantity) {
    return BuyerPrice.of(marketplace.price(buyer(), id.toString(), quantity));
  }

  @Operation(
      operationId = "requestMarketplaceQuotes",
      summary = "Ask for quotes: one per supplier. A refused part doesn't stop the others")
  @ApiResponse(responseCode = "200", description = "The quotes, and what was refused")
  @PostMapping("/quotes")
  BuyerBasketResult requestQuotes(@Valid @RequestBody BasketRequest body) {
    return BuyerBasketResult.of(
        marketplace.requestQuotes(
            buyer(),
            body.reference(),
            body.items().stream().map(ItemRequest::input).toList(),
            body.deliveryArea(),
            body.notes()));
  }

  @Operation(
      operationId = "listMarketplaceQuotes",
      summary = "The buyer's quotes, newest first, also those an assistant asked for")
  @ApiResponse(responseCode = "200", description = "A page of quotes")
  @GetMapping("/quotes")
  BuyerQuotePage quotes(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return BuyerQuotePage.of(marketplace.quotes(buyer(), page, size));
  }

  @Operation(operationId = "getMarketplaceQuote", summary = "One of the buyer's quotes")
  @ApiResponse(responseCode = "200", description = "The quote")
  @GetMapping("/quotes/{id}")
  BuyerQuote quote(@PathVariable UUID id) {
    return BuyerQuote.of(marketplace.quote(buyer(), id.toString()));
  }

  @Operation(
      operationId = "acceptMarketplaceOffer",
      summary = "Accept the supplier's offer as it was shown. Not an order and no payment")
  @ApiResponse(responseCode = "200", description = "The approved quote")
  @PostMapping("/quotes/{id}/accept")
  BuyerQuote accept(@PathVariable UUID id, @Valid @RequestBody AcceptOfferRequest body) {
    return BuyerQuote.of(marketplace.acceptOffer(buyer(), id, body.version()));
  }

  @Operation(operationId = "declineMarketplaceOffer", summary = "Decline the supplier's offer")
  @ApiResponse(responseCode = "200", description = "The declined quote")
  @PostMapping("/quotes/{id}/decline")
  BuyerQuote decline(@PathVariable UUID id, @Valid @RequestBody DeclineOfferRequest body) {
    return BuyerQuote.of(marketplace.declineOffer(buyer(), id, body.version(), body.reason()));
  }

  @Operation(
      operationId = "listMarketplaceQuoteMessages",
      summary = "The messages on one of the buyer's quotes, newest first")
  @ApiResponse(responseCode = "200", description = "A page of messages")
  @GetMapping("/quotes/{id}/messages")
  BuyerQuoteMessagePage messages(
      @PathVariable UUID id,
      @RequestParam(defaultValue = "0") @Min(0) @Max(1000) int page,
      @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size) {
    return BuyerQuoteMessagePage.of(marketplace.messages(buyer(), id, page, size));
  }

  @Operation(operationId = "writeMarketplaceQuoteMessage", summary = "Write to the supplier")
  @ApiResponse(responseCode = "201", description = "The message")
  @PostMapping("/quotes/{id}/messages")
  @ResponseStatus(HttpStatus.CREATED)
  BuyerQuoteMessage write(@PathVariable UUID id, @Valid @RequestBody MessageRequest body) {
    return BuyerQuoteMessage.of(marketplace.write(buyer(), id, body.text()));
  }

  @Operation(
      operationId = "markMarketplaceQuoteSeen",
      summary = "The buyer opened the quote: its messages count as read")
  @ApiResponse(responseCode = "204", description = "Nothing is unread")
  @PostMapping("/quotes/{id}/seen")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void seen(@PathVariable UUID id) {
    marketplace.markSeen(buyer(), id);
  }

  @Operation(
      operationId = "repeatMarketplaceQuote",
      summary = "What one of the buyer's quotes asked for, as it can be asked for now")
  @ApiResponse(responseCode = "200", description = "The lines; nothing is sent to the supplier")
  @GetMapping("/quotes/{id}/repeat")
  BuyerRepeat repeat(@PathVariable UUID id) {
    return BuyerRepeat.of(marketplace.repeat(buyer(), id.toString()));
  }

  @Operation(
      operationId = "listSavedProducts",
      summary = "The products this buyer saved, newest first")
  @ApiResponse(responseCode = "200", description = "A page of saved products")
  @GetMapping("/saved")
  BuyerSavedPage saved(
      @RequestParam(defaultValue = "0") @Min(0) @Max(SavedProducts.MAX_PER_BUYER) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return BuyerSavedPage.of(marketplace.saved(buyer(), page, size));
  }

  @Operation(
      operationId = "saveProduct",
      summary = "Save a product for later. Saving it again changes nothing")
  @ApiResponse(responseCode = "204", description = "Saved")
  @PutMapping("/saved/{productId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void save(@PathVariable UUID productId) {
    marketplace.save(buyer(), productId);
  }

  @Operation(
      operationId = "removeSavedProduct",
      summary = "Take a product off the list, also one that is no longer offered")
  @ApiResponse(responseCode = "204", description = "Not on the list any more")
  @DeleteMapping("/saved/{productId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removeSaved(@PathVariable UUID productId) {
    marketplace.removeSaved(buyer(), productId);
  }

  @Operation(operationId = "reportMarketplaceProduct", summary = "Tell our staff about a product")
  @ApiResponse(responseCode = "204", description = "Sent to our staff")
  @PostMapping("/reports")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void report(@Valid @RequestBody ReportRequest body) {
    marketplace.report(
        buyer(), null, body.productId().toString(), body.reason().name(), body.details());
  }

  private CurrentBuyer buyer() {
    return identity.currentBuyer();
  }
}
