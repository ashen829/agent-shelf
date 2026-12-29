package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.agentgateway.MarketCategory;
import com.agentshelf.agentgateway.MarketProduct;
import com.agentshelf.agentgateway.MarketProduct.Amount;
import com.agentshelf.agentgateway.MarketProductDetails;
import com.agentshelf.agentgateway.MarketSearch;
import com.agentshelf.agentgateway.MarketplaceReader;
import com.agentshelf.agentgateway.MarketplaceReader.Found;
import com.agentshelf.agentgateway.MarketplaceReader.Price;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;

/**
 * Answers {@link com.agentshelf.agentgateway.MarketplaceReader} from the marketplace's services.
 */
@Service
public class WebsiteReadService {

  private final MarketplaceCatalogService catalog;
  private final MarketplaceLooks looks;

  WebsiteReadService(MarketplaceCatalogService catalog, MarketplaceLooks looks) {
    this.catalog = catalog;
    this.looks = looks;
  }

  public Found search(MarketAudience audience, MarketSearch s, int size) {
    SearchRequest request =
        new SearchRequest(
            s.query(),
            s.category(),
            s.maxPrice(),
            s.currency(),
            s.filters(),
            s.latitude(),
            s.longitude(),
            s.radiusKm(),
            null,
            0,
            audience == MarketAudience.VISITOR
                ? Math.min(size, MarketplaceReader.MAX_FOR_VISITORS)
                : size);
    try {
      SearchResult found = catalog.search(audience, request);
      return new Found(
          found.products().stream().map(p -> product(audience, p)).toList(), found.totalProducts());
    } catch (QueryTimeoutException e) {
      throw new DomainException("That search takes too long. Use more words or a category.");
    }
  }

  public List<MarketCategory> categories(MarketAudience audience) {
    return catalog.categories(audience, 0, AgentCatalogService.MAX_CATEGORIES).categories().stream()
        .map(c ->
            new MarketCategory(
                c.name(),
                c.parent(),
                c.products(),
                c.fields().stream()
                    .map(f ->
                        new MarketCategory.Field(
                            f.key(), f.label(), f.type(), f.unit(), f.choices()))
                    .toList()))
        .toList();
  }

  public MarketProductDetails product(MarketAudience audience, UUID productId) {
    ProductDetail p =
        found(() ->
            looks.count("get_product", () -> catalog.product(audience, productId.toString())));
    ProductDetail.Seller seller = p.seller();
    return new MarketProductDetails(
        p.sku(),
        p.name(),
        p.description(),
        p.category(),
        p.unit(),
        amount(p.basePrice()),
        p.quantityPrices().stream()
            .map(q ->
                new MarketProductDetails.QuantityPrice(
                    q.minQuantity(), Objects.requireNonNull(amount(q.unitPrice()))))
            .toList(),
        audience == MarketAudience.VISITOR ? null : p.inStock(),
        p.minOrderQty(),
        p.fields().stream()
            .map(f -> new MarketProductDetails.Field(f.label(), f.unit(), f.value()))
            .toList(),
        p.location() == null ? null : p.location().name(),
        seller == null ? null : seller(seller.supplier()),
        seller == null ? List.of() : seller.deliveryAreas());
  }

  public Price price(UUID productId, int quantity) {
    PriceResult p =
        found(() -> looks.count("get_price", () -> catalog.price(productId.toString(), quantity)));
    return new Price(
        p.quantity(),
        Objects.requireNonNull(amount(p.unitPrice())),
        Objects.requireNonNull(amount(p.total())));
  }

  public List<MarketProduct> products(MarketAudience audience, Collection<UUID> productIds) {
    return catalog.products(audience, productIds).stream().map(p -> product(audience, p)).toList();
  }

  private static <T> T found(Supplier<T> read) {
    try {
      return read.get();
    } catch (AgentNotFoundException e) {
      throw new NotFoundException(String.valueOf(e.getMessage()));
    }
  }

  private static MarketProduct product(MarketAudience audience, ProductHit p) {
    return new MarketProduct(
        UUID.fromString(p.id()),
        p.sku(),
        p.name(),
        p.category(),
        p.unit(),
        amount(p.fromPrice()),
        audience == MarketAudience.VISITOR ? null : p.inStock(),
        p.minOrderQty(),
        p.thumbnailUrl(),
        p.distanceKm(),
        seller(Objects.requireNonNull(p.supplier())));
  }

  private static MarketProduct.Seller seller(SupplierInfo s) {
    return new MarketProduct.Seller(UUID.fromString(s.id()), s.name(), s.city(), s.country());
  }

  private static @Nullable Amount amount(@Nullable PriceText price) {
    return price == null ? null : new Amount(price.amount(), price.currency());
  }
}
