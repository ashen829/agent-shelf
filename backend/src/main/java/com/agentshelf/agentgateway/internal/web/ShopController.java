package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.application.MarketplaceCatalogService;
import com.agentshelf.agentgateway.internal.application.StorefrontService;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopHome;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopOptions;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopProductDetail;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopProductPage;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopProducts;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopSupplier;
import com.agentshelf.agentgateway.internal.web.ShopDtos.ShopSupplierPage;
import com.agentshelf.catalog.MarketplaceChoice;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

/** Open to everyone, so it only reads, and every call is counted by network address. */
@RestController
@RequestMapping(path = "/api/v1/shop", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Shop", description = "The public shop, without an account (ADR 0035)")
@ApiResponse(
    responseCode = "404",
    description = "Not found, or the shop is not open",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "429",
    description = "Too many calls from this network; see the Retry-After header",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class ShopController {

  private final StorefrontService shop;
  private final String appUrl;

  ShopController(StorefrontService shop, @Value("${agentshelf.app-url}") String appUrl) {
    this.shop = shop;
    this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
  }

  @InitBinder
  void keepCommas(WebDataBinder binder) {
    DetailFilters.keepCommas(binder);
  }

  @Operation(operationId = "getShopHome", summary = "What the shop's first page shows")
  @ApiResponse(responseCode = "200", description = "Some categories, products and suppliers")
  @GetMapping("/home")
  ShopHome home(HttpServletRequest request) {
    return ShopHome.of(shop.home(request.getRemoteAddr()));
  }

  @Operation(operationId = "getShopOptions", summary = "Categories, cities and currencies")
  @ApiResponse(responseCode = "200", description = "What the filters offer")
  @GetMapping("/options")
  ShopOptions options(HttpServletRequest request) {
    return ShopOptions.of(shop.options(request.getRemoteAddr()));
  }

  @Operation(
      operationId = "searchShop",
      summary = "Products, all of them unless something narrows it")
  @ApiResponse(responseCode = "200", description = "A page of products")
  @ApiResponse(
      responseCode = "422",
      description = "A value is not acceptable; the detail says why",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/products")
  ShopProductPage search(
      @RequestParam(required = false) @Nullable String q,
      @RequestParam(required = false) @Nullable String category,
      @RequestParam(required = false) @Nullable UUID supplierId,
      @RequestParam(required = false) @Nullable String city,
      @RequestParam(required = false) @Nullable String minPrice,
      @RequestParam(required = false) @Nullable String maxPrice,
      @RequestParam(required = false) @Nullable String currency,
      @RequestParam(defaultValue = "false") boolean inStock,
      @Parameter(description = DetailFilters.DESCRIPTION) @RequestParam(required = false)
          String @Nullable [] f,
      @RequestParam(defaultValue = "BEST_MATCH") MarketplaceChoice.Order sort,
      @RequestParam(defaultValue = "0") @Min(0) @Max(MarketplaceCatalogService.MAX_PAGE) int page,
      HttpServletRequest request) {
    return ShopProductPage.of(
        shop.search(
            request.getRemoteAddr(),
            new StorefrontService.Query(
                q,
                category,
                supplierId,
                city,
                minPrice,
                maxPrice,
                currency,
                inStock,
                DetailFilters.parse(f),
                sort,
                page)));
  }

  @Operation(
      operationId = "getShopFilters",
      summary = "What the products of a category can be narrowed by")
  @ApiResponse(responseCode = "200", description = "Filters, those of most products first")
  @GetMapping("/filters")
  DetailFilters.Found filters(
      @RequestParam String category,
      @RequestParam(required = false) @Nullable UUID supplierId,
      HttpServletRequest request) {
    return DetailFilters.Found.of(shop.filters(request.getRemoteAddr(), category, supplierId));
  }

  @Operation(
      operationId = "suggestInShop",
      summary = "Names that continue what a visitor types; none before the second letter")
  @ApiResponse(responseCode = "200", description = "A few categories and product names, or none")
  @ApiResponse(
      responseCode = "422",
      description = "Too long, or not text",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/suggestions")
  SuggestionsResponse suggest(
      @RequestParam(required = false) @Nullable String q, HttpServletRequest request) {
    return SuggestionsResponse.of(shop.suggest(request.getRemoteAddr(), q));
  }

  @Operation(operationId = "getShopProduct", summary = "One product, as visitors may see it")
  @ApiResponse(responseCode = "200", description = "The product")
  @GetMapping("/products/{id}")
  ShopProductDetail product(@PathVariable UUID id, HttpServletRequest request) {
    return ShopProductDetail.of(shop.product(request.getRemoteAddr(), id));
  }

  @Operation(operationId = "listSimilarShopProducts", summary = "Others of the same category")
  @ApiResponse(responseCode = "200", description = "A few products, or none")
  @GetMapping("/products/{id}/similar")
  ShopProducts similar(@PathVariable UUID id, HttpServletRequest request) {
    return ShopProducts.of(shop.similar(request.getRemoteAddr(), id));
  }

  @Operation(operationId = "listShopSuppliers", summary = "Suppliers in the shop, by name")
  @ApiResponse(responseCode = "200", description = "A page of suppliers")
  @GetMapping("/suppliers")
  ShopSupplierPage suppliers(
      @RequestParam(defaultValue = "0") @Min(0) @Max(1_000) int page, HttpServletRequest request) {
    return ShopSupplierPage.of(shop.suppliers(request.getRemoteAddr(), page));
  }

  @Operation(operationId = "getShopSupplier", summary = "One supplier")
  @ApiResponse(responseCode = "200", description = "The supplier")
  @GetMapping("/suppliers/{id}")
  ShopSupplier supplier(@PathVariable UUID id, HttpServletRequest request) {
    return ShopSupplier.of(shop.supplier(request.getRemoteAddr(), id));
  }

  /** For search engines, which find it at /shop/sitemap.xml. Only our own address and IDs. */
  @Hidden
  @GetMapping(path = "/sitemap.xml", produces = MediaType.ALL_VALUE)
  ResponseEntity<String> sitemap(HttpServletRequest request) {
    StorefrontService.Links links = shop.links(request.getRemoteAddr());
    StringBuilder xml =
        new StringBuilder(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
    link(xml, "/shop/categories");
    link(xml, "/shop/suppliers");
    links.suppliers().forEach(id -> link(xml, "/shop/suppliers/" + id));
    links.products().forEach(id -> link(xml, "/shop/products/" + id));
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_XML)
        .body(xml.append("</urlset>\n").toString());
  }

  private void link(StringBuilder xml, String path) {
    xml.append("  <url><loc>").append(HtmlUtils.htmlEscape(appUrl + path)).append("</loc></url>\n");
  }
}
