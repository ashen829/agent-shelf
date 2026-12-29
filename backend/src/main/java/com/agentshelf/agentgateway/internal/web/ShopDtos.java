package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.application.ProductDetail;
import com.agentshelf.agentgateway.internal.application.ProductHit;
import com.agentshelf.agentgateway.internal.application.SearchResult;
import com.agentshelf.agentgateway.internal.application.StorefrontService;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerFieldValue;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerMoney;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerQuantityPrice;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerSupplier;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerVariants;
import com.agentshelf.agentgateway.internal.web.BuyerMarketplaceDtos.BuyerVideo;
import com.agentshelf.marketplace.ListedSupplier;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The public shop as the website reads it. Suppliers write the texts: show them as text only. */
final class ShopDtos {

  private ShopDtos() {}

  @Schema(
      description = "A product in a list. Price and stock are null when its supplier hides them")
  record ShopProduct(
      UUID id,
      String name,
      @Schema(nullable = true) @Nullable String category,
      @Schema(nullable = true) @Nullable String unit,
      @Schema(nullable = true, description = "For one unit") @Nullable BuyerMoney price,
      @Schema(nullable = true, description = "The lowest unit price, for larger quantities")
          @Nullable BuyerMoney fromPrice,
      @Schema(nullable = true) @Nullable Boolean inStock,
      @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
          @Nullable Integer minOrderQty,
      @Schema(nullable = true, description = "How many variants it stands for; null: only itself")
          @Nullable Integer variants,
      @Schema(nullable = true) @Nullable String thumbnailUrl,
      BuyerSupplier supplier) {

    static ShopProduct of(ProductHit p) {
      return new ShopProduct(
          UUID.fromString(p.id()),
          p.name(),
          p.category(),
          p.unit(),
          BuyerMoney.of(p.basePrice()),
          BuyerMoney.of(p.fromPrice()),
          p.priceByQuoteOnly() ? null : p.inStock(),
          p.minOrderQty(),
          p.variants(),
          p.thumbnailUrl(),
          Objects.requireNonNull(BuyerSupplier.of(p.supplier())));
    }
  }

  record ShopProducts(List<ShopProduct> items) {
    static ShopProducts of(List<ProductHit> hits) {
      return new ShopProducts(hits.stream().map(ShopProduct::of).toList());
    }
  }

  record ShopProductPage(
      List<ShopProduct> items, int page, int size, long totalItems, int totalPages) {
    static ShopProductPage of(SearchResult r) {
      return new ShopProductPage(
          r.products().stream().map(ShopProduct::of).toList(),
          r.page(),
          r.size(),
          r.totalProducts(),
          r.totalPages());
    }
  }

  record ShopCategory(
      String name,
      @Schema(nullable = true, description = "The category it is under") @Nullable String parent,
      @Schema(description = "Also those of its subcategories") long products,
      @Schema(nullable = true, description = "A photo of one of its products")
          @Nullable String imageUrl) {
    static ShopCategory of(StorefrontService.Category c) {
      return new ShopCategory(c.name(), c.parent(), c.products(), c.imageUrl());
    }
  }

  @Schema(description = "A supplier our staff checked")
  record ShopSupplier(
      UUID id,
      String name,
      @Schema(nullable = true) @Nullable String summary,
      @Schema(nullable = true) @Nullable String website,
      @Schema(nullable = true) @Nullable String city,
      @Schema(nullable = true) @Nullable String country,
      @Schema(nullable = true) @Nullable String logoUrl) {

    static ShopSupplier of(StorefrontService.Seller seller) {
      ListedSupplier s = seller.supplier();
      return new ShopSupplier(
          s.supplierId(),
          s.name(),
          s.summary(),
          s.website(),
          s.city(),
          s.country(),
          seller.logoUrl());
    }
  }

  record ShopSupplierPage(
      List<ShopSupplier> items, int page, int size, long totalItems, int totalPages) {
    static ShopSupplierPage of(StorefrontService.SupplierPage p) {
      int size = StorefrontService.SUPPLIERS_PER_PAGE;
      return new ShopSupplierPage(
          p.items().stream().map(ShopSupplier::of).toList(),
          p.page(),
          size,
          p.total(),
          Math.toIntExact((p.total() + size - 1) / size));
    }
  }

  record ShopHome(
      List<ShopCategory> categories, List<ShopProduct> products, List<ShopSupplier> suppliers) {
    static ShopHome of(StorefrontService.Home h) {
      return new ShopHome(
          h.categories().stream().map(ShopCategory::of).toList(),
          h.products().stream().map(ShopProduct::of).toList(),
          h.suppliers().stream().map(ShopSupplier::of).toList());
    }
  }

  @Schema(description = "What the filters offer")
  record ShopOptions(List<ShopCategory> categories, List<String> cities, List<String> currencies) {
    static ShopOptions of(StorefrontService.Options o) {
      return new ShopOptions(
          o.categories().stream().map(ShopCategory::of).toList(), o.cities(), o.currencies());
    }
  }

  record ShopPhoto(
      String url, String thumbnailUrl, @Schema(nullable = true) @Nullable String altText) {}

  @Schema(description = "Price and stock are null when the supplier hides them from visitors")
  record ShopProductDetail(
      UUID id,
      String sku,
      String name,
      @Schema(nullable = true) @Nullable String description,
      @Schema(nullable = true) @Nullable String category,
      @Schema(nullable = true) @Nullable String unit,
      @Schema(nullable = true) @Nullable BuyerMoney price,
      List<BuyerQuantityPrice> quantityPrices,
      @Schema(nullable = true) @Nullable Boolean inStock,
      @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
          @Nullable Integer minOrderQty,
      List<BuyerFieldValue> fields,
      @Schema(nullable = true, description = "This product and its variants; null: it has none")
          @Nullable BuyerVariants variants,
      List<ShopPhoto> photos,
      List<BuyerVideo> videos,
      @Schema(nullable = true) @Nullable String location,
      ShopSupplier supplier,
      @Schema(description = "Areas the supplier delivers to; empty: not limited")
          List<String> deliveryAreas) {

    static ShopProductDetail of(StorefrontService.Product product) {
      ProductDetail p = product.detail();
      ProductDetail.Seller seller = Objects.requireNonNull(p.seller());
      return new ShopProductDetail(
          UUID.fromString(p.id()),
          p.sku(),
          p.name(),
          p.description(),
          p.category(),
          p.unit(),
          BuyerMoney.of(p.basePrice()),
          p.quantityPrices().stream()
              .map(q ->
                  new BuyerQuantityPrice(
                      q.minQuantity(),
                      new BuyerMoney(q.unitPrice().amount(), q.unitPrice().currency())))
              .toList(),
          p.priceByQuoteOnly() ? null : p.inStock(),
          p.minOrderQty(),
          p.fields().stream().map(BuyerFieldValue::of).toList(),
          BuyerVariants.of(p.variants()),
          p.photos().stream()
              .map(f -> new ShopPhoto(f.url(), f.thumbnailUrl(), f.altText()))
              .toList(),
          p.videos().stream().map(v -> new BuyerVideo(v.url(), v.description())).toList(),
          p.location() == null ? null : p.location().name(),
          new ShopSupplier(
              UUID.fromString(seller.supplier().id()),
              seller.supplier().name(),
              seller.summary(),
              seller.website(),
              seller.supplier().city(),
              seller.supplier().country(),
              product.logoUrl()),
          seller.deliveryAreas());
    }
  }
}
