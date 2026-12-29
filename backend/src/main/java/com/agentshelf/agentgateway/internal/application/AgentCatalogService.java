package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal.SupplierKey;
import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.catalog.ProductDetails;
import com.agentshelf.catalog.ProductProfile;
import com.agentshelf.catalog.ProductSummary;
import com.agentshelf.media.MediaApi;
import com.agentshelf.media.ProductMedia;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceQuote;
import com.agentshelf.rules.TierPrice;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an AI buying agent may read. Every input is checked here, and every read is for the supplier
 * of the agent's key. Never calls an LLM.
 */
@Service
public class AgentCatalogService {

  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 50;
  public static final int MAX_PAGE = 1_000;
  public static final int MAX_CATEGORIES = 20;
  public static final int MAX_FIELD_TEXT = 2_000;
  private final CatalogApi catalog;
  private final PriceCalculator calculator;
  private final MediaApi media;

  AgentCatalogService(CatalogApi catalog, PriceCalculator calculator, MediaApi media) {
    this.catalog = catalog;
    this.media = media;
    this.calculator = calculator;
  }

  /**
   * Active products that match everything asked for: words, a category, a highest price for one
   * unit, values of the category's fields, and a distance from a place. Each has its base price and
   * the lowest price its quantity prices reach. Nearest first when there is a place and no words.
   *
   * @throws DomainException if an input is out of range (the message is safe to show to the agent)
   */
  @Transactional(readOnly = true)
  public SearchResult search(SupplierKey agent, SearchRequest request) {
    if (request.currency() != null || request.supplierId() != null) {
      throw new DomainException(
          "currency and supplierId are for the marketplace: this key opens one supplier.");
    }
    CatalogSearch query = AgentInputs.search(request);
    int pageNumber = AgentInputs.page(request.page(), MAX_PAGE);
    int pageSize = AgentInputs.size(request.size(), DEFAULT_SIZE, MAX_SIZE);
    UUID supplierId = agent.supplierId();
    Page<ProductSummary> found = catalog.searchProducts(supplierId, query, pageNumber, pageSize);
    Map<UUID, Money> bases = new LinkedHashMap<>();
    found.forEach(p -> bases.put(p.id(), p.price()));
    Map<UUID, Money> from = calculator.fromPrices(supplierId, bases);
    Map<UUID, String> thumbnails = media.thumbnails(supplierId, bases.keySet());
    List<ProductHit> hits =
        found.getContent().stream()
            .map(p ->
                new ProductHit(
                    p.id().toString(),
                    p.sku(),
                    p.name(),
                    p.category(),
                    p.unit(),
                    PriceText.of(p.price()),
                    PriceText.of(from.getOrDefault(p.id(), p.price())),
                    false,
                    p.inStock(),
                    p.minOrderQty(),
                    null,
                    thumbnails.get(p.id()),
                    AgentInputs.rounded(p.distanceKm()),
                    null))
            .toList();
    return new SearchResult(
        hits, found.getNumber(), found.getSize(), found.getTotalElements(), found.getTotalPages());
  }

  /** The supplier's categories by name, with the fields an agent can filter by. */
  @Transactional(readOnly = true)
  public CategoryList categories(
      SupplierKey agent, @Nullable Integer page, @Nullable Integer size) {
    return CategoryList.of(
        catalog
            .categories(
                agent.supplierId(),
                AgentInputs.page(page, MAX_PAGE),
                AgentInputs.size(size, MAX_CATEGORIES, MAX_CATEGORIES))
            .map(c ->
                CategoryList.Entry.of(c.name(), c.parent(), c.activeProducts(), null, c.fields())));
  }

  /**
   * One active product in full: its quantity prices as a buyer gets them, its field values, photos,
   * videos and location.
   *
   * @throws DomainException if there is no such active product of the agent's supplier
   */
  @Transactional(readOnly = true)
  public ProductDetail product(SupplierKey agent, String productId) {
    UUID supplierId = agent.supplierId();
    ProductProfile profile =
        catalog
            .activeProductProfile(supplierId, AgentInputs.productId(productId))
            .orElseThrow(ProductNotFoundException::new);
    return detail(supplierId, profile, true, true, null);
  }

  /** The answer about one product, without its prices or location if the supplier hides them. */
  ProductDetail detail(
      UUID supplierId,
      ProductProfile profile,
      boolean pricesShown,
      boolean locationShown,
      ProductDetail.@Nullable Seller seller) {
    ProductDetails p = profile.details();
    ProductMedia shown = media.ofProduct(supplierId, p.id());
    ProductProfile.Location at = locationShown ? profile.location() : null;
    List<ProductDetail.QuantityPrice> tiers =
        (pricesShown ? calculator.tierPrices(supplierId, p.id(), p.price()) : List.<TierPrice>of())
            .stream()
                .map(t ->
                    new ProductDetail.QuantityPrice(
                        t.minQuantity(), PriceText.of(t.unitPrice()), t.limitedByMaxDiscount()))
                .toList();
    return new ProductDetail(
        p.id().toString(),
        p.sku(),
        p.name(),
        p.description(),
        p.category(),
        p.unit(),
        pricesShown ? PriceText.of(p.price()) : null,
        !pricesShown,
        tiers,
        p.stockQty() > 0,
        p.minOrderQty(),
        profile.fields().stream().map(AgentCatalogService::fieldValue).toList(),
        profile.variants(),
        shown.photos().stream()
            .map(m -> new ProductDetail.Photo(m.url(), m.thumbnailUrl(), m.altText()))
            .toList(),
        shown.videos().stream()
            .map(m -> new ProductDetail.Video(m.url(), m.description()))
            .toList(),
        at == null
            ? null
            : new ProductDetail.Location(
                at.name(), at.latitude().toPlainString(), at.longitude().toPlainString()),
        seller);
  }

  private static ProductDetail.FieldValue fieldValue(ProductProfile.FieldValue f) {
    boolean cut = f.value() instanceof String s && s.length() > MAX_FIELD_TEXT;
    Object value = cut ? cut((String) f.value()) : f.value();
    return new ProductDetail.FieldValue(f.key(), f.label(), f.type(), f.unit(), value, cut);
  }

  /** The first {@link #MAX_FIELD_TEXT} characters, never half of a surrogate pair. */
  private static String cut(String text) {
    int end = Character.isHighSurrogate(text.charAt(MAX_FIELD_TEXT - 1)) ? 1 : 0;
    return text.substring(0, MAX_FIELD_TEXT - end);
  }

  /**
   * What {@code quantity} units of one active product cost, after quantity prices and the
   * supplier's maximum discount.
   *
   * @throws DomainException if there is no such product or the quantity is out of range
   */
  @Transactional(readOnly = true)
  public PriceResult price(SupplierKey agent, String productId, @Nullable Integer quantity) {
    return price(
        agent.supplierId(), AgentInputs.productId(productId), AgentInputs.quantity(quantity));
  }

  PriceResult price(UUID supplierId, UUID id, int quantity) {
    PriceQuote quote = quote(supplierId, id, quantity);
    return new PriceResult(
        id.toString(),
        quote.quantity(),
        PriceText.of(quote.unitPrice()),
        PriceText.of(quote.total()),
        PriceText.of(quote.basePrice()),
        quote.tierMinQuantity(),
        quote.limitedByMaxDiscount());
  }

  /**
   * Whether the supplier has at least {@code quantity} units of one active product.
   *
   * @throws DomainException if there is no such product or the quantity is out of range
   */
  @Transactional(readOnly = true)
  public StockResult stock(SupplierKey agent, String productId, @Nullable Integer quantity) {
    int asked = AgentInputs.quantity(quantity);
    ProductDetails p = activeProduct(agent.supplierId(), productId);
    return StockResult.of(p, asked, true);
  }

  private PriceQuote quote(UUID supplierId, UUID id, int quantity) {
    try {
      return calculator.quoteActive(supplierId, id, quantity);
    } catch (NotFoundException e) {
      throw new ProductNotFoundException();
    }
  }

  private ProductDetails activeProduct(UUID supplierId, String productId) {
    return catalog
        .activeProductDetails(supplierId, AgentInputs.productId(productId))
        .orElseThrow(ProductNotFoundException::new);
  }
}
