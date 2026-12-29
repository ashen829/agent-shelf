package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.application.BasketResult;
import com.agentshelf.agentgateway.internal.application.BuyerWebsiteService;
import com.agentshelf.agentgateway.internal.application.PriceResult;
import com.agentshelf.agentgateway.internal.application.PriceText;
import com.agentshelf.agentgateway.internal.application.ProductDetail;
import com.agentshelf.agentgateway.internal.application.ProductHit;
import com.agentshelf.agentgateway.internal.application.QuoteItemInput;
import com.agentshelf.agentgateway.internal.application.QuoteList;
import com.agentshelf.agentgateway.internal.application.QuoteResult;
import com.agentshelf.agentgateway.internal.application.RepeatItem;
import com.agentshelf.agentgateway.internal.application.SavedList;
import com.agentshelf.agentgateway.internal.application.SearchResult;
import com.agentshelf.agentgateway.internal.application.SupplierInfo;
import com.agentshelf.catalog.MarketplaceMenuItem;
import com.agentshelf.catalog.ProductVariants;
import com.agentshelf.marketplace.ReportReason;
import com.agentshelf.quotes.QuoteMessage;
import com.agentshelf.quotes.QuoteSide;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.rules.PriceCalculator;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;

/**
 * The marketplace as the website reads it. Product and supplier text is written by suppliers: show
 * it as text only.
 */
final class BuyerMarketplaceDtos {

  private BuyerMarketplaceDtos() {}

  record BuyerMoney(
      @Schema(type = "string", example = "12.5000", description = "Decimal, 4 places")
          String amount,
      @Schema(example = "USD") String currency) {

    static @Nullable BuyerMoney of(@Nullable PriceText price) {
      return price == null ? null : new BuyerMoney(price.amount(), price.currency());
    }
  }

  record BuyerSupplier(
      UUID id,
      String name,
      @Schema(nullable = true) @Nullable String city,
      @Schema(nullable = true) @Nullable String country) {

    static @Nullable BuyerSupplier of(@Nullable SupplierInfo s) {
      return s == null
          ? null
          : new BuyerSupplier(UUID.fromString(s.id()), s.name(), s.city(), s.country());
    }
  }

  record BuyerProductHit(
      UUID id,
      String sku,
      String name,
      @Schema(nullable = true) @Nullable String category,
      @Schema(nullable = true) @Nullable String unit,
      @Schema(nullable = true, description = "The lowest unit price; null: by quote only")
          @Nullable BuyerMoney fromPrice,
      boolean inStock,
      @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
          @Nullable Integer minOrderQty,
      @Schema(nullable = true, description = "How many variants it stands for; null: only itself")
          @Nullable Integer variants,
      @Schema(nullable = true) @Nullable String thumbnailUrl,
      @Schema(nullable = true) @Nullable BuyerSupplier supplier) {

    static BuyerProductHit of(ProductHit p) {
      return new BuyerProductHit(
          UUID.fromString(p.id()),
          p.sku(),
          p.name(),
          p.category(),
          p.unit(),
          BuyerMoney.of(p.fromPrice()),
          p.inStock(),
          p.minOrderQty(),
          p.variants(),
          p.thumbnailUrl(),
          BuyerSupplier.of(p.supplier()));
    }
  }

  private static final String GONE = "As a search shows it now; null: no longer offered";

  record BuyerSavedProduct(
      UUID productId,
      @Schema(description = "The name when it was saved") String name,
      Instant savedAt,
      @Schema(nullable = true, description = GONE) @Nullable BuyerProductHit product) {}

  record BuyerSavedPage(
      List<BuyerSavedProduct> items, int page, int size, long totalItems, int totalPages) {

    static BuyerSavedPage of(SavedList found) {
      return new BuyerSavedPage(
          found.items().stream()
              .map(s ->
                  new BuyerSavedProduct(s.productId(), s.name(), s.savedAt(), hit(s.product())))
              .toList(),
          found.page(),
          found.size(),
          found.totalItems(),
          found.totalPages());
    }
  }

  record BuyerRepeatItem(
      UUID productId,
      @Schema(description = "The name in the quote") String name,
      int quantity,
      @Schema(nullable = true, description = GONE) @Nullable BuyerProductHit product) {}

  record BuyerRepeat(List<BuyerRepeatItem> items) {

    static BuyerRepeat of(List<RepeatItem> items) {
      return new BuyerRepeat(
          items.stream()
              .map(i ->
                  new BuyerRepeatItem(
                      UUID.fromString(i.productId()), i.name(), i.quantity(), hit(i.product())))
              .toList());
    }
  }

  private static @Nullable BuyerProductHit hit(@Nullable ProductHit p) {
    return p == null ? null : BuyerProductHit.of(p);
  }

  record BuyerProductPage(
      List<BuyerProductHit> items, int page, int size, long totalItems, int totalPages) {

    static BuyerProductPage of(SearchResult found) {
      return new BuyerProductPage(
          found.products().stream().map(BuyerProductHit::of).toList(),
          found.page(),
          found.size(),
          found.totalProducts(),
          found.totalPages());
    }
  }

  record BuyerCategory(
      String name,
      @Schema(nullable = true, description = "The category it is under") @Nullable String parent,
      @Schema(description = "Also those of its subcategories") long products) {}

  record BuyerCategories(List<BuyerCategory> items) {

    static BuyerCategories of(List<MarketplaceMenuItem> menu) {
      return new BuyerCategories(
          menu.stream().map(c -> new BuyerCategory(c.name(), c.parent(), c.products())).toList());
    }
  }

  record BuyerQuantityPrice(int minQuantity, BuyerMoney unitPrice) {}

  @Schema(description = "A public field of the product; more than one value for a choice list")
  record BuyerFieldValue(
      String label,
      String type,
      @Schema(nullable = true) @Nullable String unit,
      List<String> values) {

    static BuyerFieldValue of(ProductDetail.FieldValue f) {
      List<String> values =
          f.value() instanceof List<?> several
              ? several.stream().map(String::valueOf).toList()
              : List.of(String.valueOf(f.value()));
      return new BuyerFieldValue(f.label(), f.type(), f.unit(), values);
    }
  }

  record BuyerPhoto(String url, @Schema(nullable = true) @Nullable String altText) {}

  record BuyerVideo(String url, @Schema(nullable = true) @Nullable String description) {}

  record BuyerVariant(
      UUID id,
      String name,
      @Schema(description = "A text for each field; empty where it has no value")
          List<String> values) {}

  record BuyerVariants(
      @Schema(description = "What the variants differ in; empty: only in their names")
          List<String> fields,
      List<BuyerVariant> items) {

    static @Nullable BuyerVariants of(@Nullable ProductVariants v) {
      return v == null
          ? null
          : new BuyerVariants(
              v.fields(),
              v.items().stream().map(i -> new BuyerVariant(i.id(), i.name(), i.values())).toList());
    }
  }

  record BuyerProduct(
      UUID id,
      String sku,
      String name,
      @Schema(nullable = true) @Nullable String description,
      @Schema(nullable = true) @Nullable String category,
      @Schema(nullable = true) @Nullable String unit,
      @Schema(nullable = true, description = "null: by quote only") @Nullable BuyerMoney basePrice,
      List<BuyerQuantityPrice> quantityPrices,
      boolean inStock,
      @Schema(nullable = true, description = "The smallest quantity sold; null: no minimum")
          @Nullable Integer minOrderQty,
      List<BuyerFieldValue> fields,
      @Schema(nullable = true, description = "This product and its variants; null: it has none")
          @Nullable BuyerVariants variants,
      List<BuyerPhoto> photos,
      List<BuyerVideo> videos,
      @Schema(nullable = true) @Nullable String location,
      @Schema(nullable = true) @Nullable BuyerSupplier supplier,
      @Schema(nullable = true) @Nullable String supplierSummary,
      @Schema(nullable = true) @Nullable String supplierWebsite,
      @Schema(description = "Areas the supplier delivers to; empty: not limited")
          List<String> deliveryAreas,
      @Schema(description = "On this buyer's list of saved products") boolean saved) {

    static BuyerProduct of(BuyerWebsiteService.Opened opened) {
      ProductDetail p = opened.product();
      ProductDetail.Seller seller = p.seller();
      return new BuyerProduct(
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
          p.inStock(),
          p.minOrderQty(),
          p.fields().stream().map(BuyerFieldValue::of).toList(),
          BuyerVariants.of(p.variants()),
          p.photos().stream().map(f -> new BuyerPhoto(f.url(), f.altText())).toList(),
          p.videos().stream().map(v -> new BuyerVideo(v.url(), v.description())).toList(),
          p.location() == null ? null : p.location().name(),
          seller == null ? null : BuyerSupplier.of(seller.supplier()),
          seller == null ? null : seller.summary(),
          seller == null ? null : seller.website(),
          seller == null ? List.of() : seller.deliveryAreas(),
          opened.saved());
    }
  }

  record BuyerPrice(int quantity, BuyerMoney unitPrice, BuyerMoney total) {

    static BuyerPrice of(PriceResult p) {
      return new BuyerPrice(
          p.quantity(),
          new BuyerMoney(p.unitPrice().amount(), p.unitPrice().currency()),
          new BuyerMoney(p.total().amount(), p.total().currency()));
    }
  }

  @Schema(name = "BuyerQuoteItemRequest")
  record ItemRequest(
      @NotNull UUID productId, @Min(1) @Max(PriceCalculator.MAX_QUANTITY) int quantity) {

    QuoteItemInput input() {
      return new QuoteItemInput(productId.toString(), quantity);
    }
  }

  @Schema(name = "BuyerQuoteRequest")
  record BasketRequest(
      @NotBlank
          @Size(max = 64)
          @Schema(description = "The buyer's own reference. Sending it again makes nothing new")
          String reference,
      @NotEmpty @Size(max = PriceCalculator.MAX_ORDER_LINES) List<@Valid ItemRequest> items,
      @Schema(nullable = true) @Size(max = 100) @Nullable String deliveryArea,
      @Schema(nullable = true) @Size(max = 1000) @Nullable String notes) {}

  record BuyerQuoteLine(
      UUID productId,
      String sku,
      String name,
      int quantity,
      @Schema(nullable = true) @Nullable BuyerMoney unitPrice,
      @Schema(nullable = true) @Nullable BuyerMoney lineTotal,
      @Schema(nullable = true, description = "What was asked for, if the supplier changed it")
          @Nullable Integer askedQuantity,
      @Schema(nullable = true, description = "The earlier price, if it was shown and changed")
          @Nullable BuyerMoney askedUnitPrice) {}

  /** A product the supplier left out of the approved quote or the offer. */
  record BuyerQuoteLeftOut(String sku, String name, int quantity) {}

  record BuyerQuote(
      UUID id,
      @Schema(description = "Send this back when answering an offer") long version,
      String reference,
      QuoteStatus status,
      @Schema(nullable = true, description = "null: the supplier gives prices with the approval")
          @Nullable BuyerMoney subtotal,
      @Schema(nullable = true) @Nullable String deliveryArea,
      Instant expiresAt,
      Instant createdAt,
      @Schema(nullable = true) @Nullable Instant decidedAt,
      @Schema(nullable = true) @Nullable String supplierMessage,
      List<BuyerQuoteLine> lines,
      List<BuyerQuoteLeftOut> leftOut,
      @Schema(nullable = true, description = "When the buyer answered an offer")
          @Nullable Instant answeredAt,
      @Schema(description = "Whether buyer and supplier can write to each other now")
          boolean messagesOpen,
      @Schema(nullable = true) @Nullable BuyerSupplier supplier,
      @Schema(nullable = true, description = "Set once the quote is approved")
          @Nullable String supplierEmail) {

    static BuyerQuote of(QuoteResult q) {
      QuoteResult.Seller seller = q.seller();
      return new BuyerQuote(
          UUID.fromString(q.quoteId()),
          q.version(),
          q.buyerRef(),
          QuoteStatus.valueOf(q.status()),
          BuyerMoney.of(q.subtotal()),
          q.deliveryArea(),
          Instant.parse(q.expiresAt()),
          Instant.parse(q.requestedAt()),
          q.decidedAt() == null ? null : Instant.parse(q.decidedAt()),
          q.supplierMessage(),
          q.lines().stream()
              .map(l ->
                  new BuyerQuoteLine(
                      UUID.fromString(l.productId()),
                      l.sku(),
                      l.name(),
                      l.quantity(),
                      BuyerMoney.of(l.unitPrice()),
                      BuyerMoney.of(l.lineTotal()),
                      l.askedQuantity(),
                      BuyerMoney.of(l.askedUnitPrice())))
              .toList(),
          q.leftOut().stream()
              .map(l -> new BuyerQuoteLeftOut(l.sku(), l.name(), l.quantity()))
              .toList(),
          q.answeredAt() == null ? null : Instant.parse(q.answeredAt()),
          QuoteStatus.valueOf(q.status()).takesMessages(),
          seller == null ? null : BuyerSupplier.of(seller.supplier()),
          seller == null ? null : seller.contactEmail());
    }
  }

  record BuyerRefusal(
      @Schema(nullable = true) @Nullable BuyerSupplier supplier,
      List<UUID> productIds,
      String reason) {}

  record BuyerBasketResult(List<BuyerQuote> quotes, List<BuyerRefusal> refused) {

    static BuyerBasketResult of(BasketResult made) {
      return new BuyerBasketResult(
          made.quotes().stream().map(BuyerQuote::of).toList(),
          made.refused().stream()
              .map(r ->
                  new BuyerRefusal(
                      BuyerSupplier.of(r.supplier()),
                      r.productIds().stream().map(UUID::fromString).toList(),
                      r.reason()))
              .toList());
    }
  }

  record BuyerQuoteEntry(
      UUID id,
      String reference,
      QuoteStatus status,
      @Schema(nullable = true) @Nullable BuyerMoney subtotal,
      int itemCount,
      @Schema(nullable = true) @Nullable String supplierName,
      @Schema(description = "Messages of the supplier the buyer hasn't read") int unreadMessages,
      Instant expiresAt,
      Instant createdAt) {}

  record BuyerQuotePage(
      List<BuyerQuoteEntry> items, int page, int size, long totalItems, int totalPages) {

    static BuyerQuotePage of(QuoteList found) {
      return new BuyerQuotePage(
          found.quotes().stream()
              .map(e ->
                  new BuyerQuoteEntry(
                      UUID.fromString(e.quote().quoteId()),
                      e.quote().buyerRef(),
                      QuoteStatus.valueOf(e.quote().status()),
                      BuyerMoney.of(e.quote().subtotal()),
                      e.itemCount(),
                      e.supplierName(),
                      e.unreadMessages(),
                      Instant.parse(e.quote().expiresAt()),
                      Instant.parse(e.quote().requestedAt())))
              .toList(),
          found.page(),
          found.size(),
          found.totalItems(),
          found.totalPages());
    }
  }

  record BuyerQuoteMessage(
      UUID id,
      QuoteSide author,
      @Schema(description = "The author's own words. Untrusted text.") String text,
      Instant createdAt) {

    static BuyerQuoteMessage of(QuoteMessage m) {
      return new BuyerQuoteMessage(m.id(), m.author(), m.text(), m.createdAt());
    }
  }

  record BuyerQuoteMessagePage(
      List<BuyerQuoteMessage> items, int page, int size, long totalItems, int totalPages) {

    static BuyerQuoteMessagePage of(Page<QuoteMessage> found) {
      return new BuyerQuoteMessagePage(
          found.stream().map(BuyerQuoteMessage::of).toList(),
          found.getNumber(),
          found.getSize(),
          found.getTotalElements(),
          found.getTotalPages());
    }
  }

  @Schema(name = "BuyerQuoteMessageRequest")
  record MessageRequest(@NotBlank @Size(max = 1000) String text) {}

  @Schema(name = "BuyerAcceptOfferRequest")
  record AcceptOfferRequest(
      @Schema(description = "The version of the quote the buyer saw") @NotNull Long version) {}

  @Schema(name = "BuyerDeclineOfferRequest")
  record DeclineOfferRequest(
      @Schema(description = "The version of the quote the buyer saw") @NotNull Long version,
      @Schema(nullable = true, description = "The supplier sees it as a message") @Size(max = 1000)
          @Nullable String reason) {}

  @Schema(name = "BuyerReportRequest")
  record ReportRequest(
      @NotNull UUID productId,
      @NotNull ReportReason reason,
      @Schema(nullable = true) @Size(max = 1000) @Nullable String details) {}
}
