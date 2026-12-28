package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.catalog.CategoryInfo;
import com.agentshelf.catalog.ProductDetails;
import com.agentshelf.catalog.ProductProfile;
import com.agentshelf.catalog.ProductSummary;
import com.agentshelf.media.MediaApi;
import com.agentshelf.media.ProductMedia;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceQuote;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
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

  public static final int MAX_QUERY = 200;
  public static final int MAX_CATEGORY = 100;
  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 50;
  public static final int MAX_PAGE = 1_000;
  public static final int MAX_CATEGORIES = 20;
  public static final int MAX_RADIUS_KM = 500;
  public static final int MAX_FIELD_TEXT = 2_000;
  private static final Pattern PRICE_TEXT = Pattern.compile("\\d{1,12}(\\.\\d{1,4})?");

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
  public SearchResult search(AgentPrincipal agent, SearchRequest request) {
    String text = request.query() == null ? "" : text(request.query(), "query", MAX_QUERY);
    String category =
        request.category() == null ? "" : text(request.category(), "category", MAX_CATEGORY);
    BigDecimal ceiling = request.maxPrice() == null ? null : price(request.maxPrice());
    CatalogSearch.Near near = near(request);
    if (text.isEmpty() && category.isEmpty() && near == null) {
      throw new DomainException(
          "query must not be empty, unless you search in a category or near a place.");
    }
    int pageNumber = page(request.page());
    int pageSize = size(request.size(), DEFAULT_SIZE, MAX_SIZE);

    UUID supplierId = agent.onlySupplier();
    Page<ProductSummary> found =
        catalog.searchProducts(
            supplierId,
            new CatalogSearch(
                text.isEmpty() ? null : text,
                category.isEmpty() ? null : category,
                ceiling,
                request.filters() == null ? Map.of() : request.filters(),
                near),
            pageNumber,
            pageSize);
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
                    p.inStock(),
                    thumbnails.get(p.id()),
                    rounded(p.distanceKm())))
            .toList();
    return new SearchResult(
        hits, found.getNumber(), found.getSize(), found.getTotalElements(), found.getTotalPages());
  }

  /** The supplier's categories by name, with the fields an agent can filter by. */
  @Transactional(readOnly = true)
  public CategoryList categories(
      AgentPrincipal agent, @Nullable Integer page, @Nullable Integer size) {
    Page<CategoryInfo> found =
        catalog.categories(
            agent.onlySupplier(), page(page), size(size, MAX_CATEGORIES, MAX_CATEGORIES));
    return new CategoryList(
        found.getContent().stream()
            .map(c ->
                new CategoryList.Entry(
                    c.name(),
                    c.activeProducts(),
                    c.fields().stream()
                        .map(f ->
                            new CategoryList.Field(
                                f.key(), f.label(), f.type(), f.unit(), f.choices()))
                        .toList()))
            .toList(),
        found.getNumber(),
        found.getSize(),
        found.getTotalElements(),
        found.getTotalPages());
  }

  /**
   * One active product in full: its quantity prices as a buyer gets them, its field values, photos,
   * videos and location.
   *
   * @throws DomainException if there is no such active product of the agent's supplier
   */
  @Transactional(readOnly = true)
  public ProductDetail product(AgentPrincipal agent, String productId) {
    UUID supplierId = agent.onlySupplier();
    ProductProfile profile =
        catalog
            .activeProductProfile(supplierId, productId(productId))
            .orElseThrow(ProductNotFoundException::new);
    ProductDetails p = profile.details();
    ProductMedia shown = media.ofProduct(supplierId, p.id());
    ProductProfile.Location at = profile.location();
    List<ProductDetail.QuantityPrice> tiers =
        calculator.tierPrices(supplierId, p.id(), p.price()).stream()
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
        PriceText.of(p.price()),
        tiers,
        p.stockQty() > 0,
        profile.fields().stream().map(AgentCatalogService::fieldValue).toList(),
        shown.photos().stream()
            .map(m -> new ProductDetail.Photo(m.url(), m.thumbnailUrl(), m.altText()))
            .toList(),
        shown.videos().stream()
            .map(m -> new ProductDetail.Video(m.url(), m.description()))
            .toList(),
        at == null
            ? null
            : new ProductDetail.Location(
                at.name(), at.latitude().toPlainString(), at.longitude().toPlainString()));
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
  public PriceResult price(AgentPrincipal agent, String productId, @Nullable Integer quantity) {
    UUID supplierId = agent.onlySupplier();
    UUID id = productId(productId);
    PriceQuote quote = quote(supplierId, id, quantity(quantity));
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
  public StockResult stock(AgentPrincipal agent, String productId, @Nullable Integer quantity) {
    int asked = quantity(quantity);
    ProductDetails p = activeProduct(agent.onlySupplier(), productId);
    return new StockResult(p.id().toString(), asked, p.stockQty() >= asked, p.stockQty());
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
        .activeProductDetails(supplierId, productId(productId))
        .orElseThrow(ProductNotFoundException::new);
  }

  /** A malformed ID looks the same as an unknown one: an agent learns nothing from the answer. */
  private static UUID productId(String value) {
    try {
      return UUID.fromString(value.strip());
    } catch (IllegalArgumentException e) {
      throw new ProductNotFoundException();
    }
  }

  private static int quantity(@Nullable Integer quantity) {
    if (quantity == null || quantity < 1 || quantity > PriceCalculator.MAX_QUANTITY) {
      throw new DomainException(
          "quantity must be a whole number between 1 and " + PriceCalculator.MAX_QUANTITY + ".");
    }
    return quantity;
  }

  private static int page(@Nullable Integer page) {
    int number = page == null ? 0 : page;
    if (number < 0 || number > MAX_PAGE) {
      throw new DomainException("page must be between 0 and " + MAX_PAGE + ".");
    }
    return number;
  }

  private static int size(@Nullable Integer size, int standard, int max) {
    int chosen = size == null ? standard : size;
    if (chosen < 1 || chosen > max) {
      throw new DomainException("size must be between 1 and " + max + ".");
    }
    return chosen;
  }

  private static CatalogSearch.@Nullable Near near(SearchRequest request) {
    if (!request.nearPlace()) {
      return null;
    }
    Double latitude = request.latitude();
    Double longitude = request.longitude();
    Double radius = request.radiusKm();
    if (latitude == null || longitude == null || radius == null) {
      throw new DomainException(
          "Give latitude, longitude and radiusKm together to search near a place.");
    }
    // Written so that NaN is refused too.
    if (!(latitude >= -90 && latitude <= 90)) {
      throw new DomainException("latitude must be between -90 and 90.");
    }
    if (!(longitude >= -180 && longitude <= 180)) {
      throw new DomainException("longitude must be between -180 and 180.");
    }
    if (!(radius >= 1 && radius <= MAX_RADIUS_KM)) {
      throw new DomainException("radiusKm must be between 1 and " + MAX_RADIUS_KM + ".");
    }
    return new CatalogSearch.Near(latitude, longitude, radius);
  }

  private static @Nullable BigDecimal rounded(@Nullable Double km) {
    return km == null ? null : BigDecimal.valueOf(km).setScale(1, RoundingMode.HALF_UP);
  }

  /** A price for one unit as plain decimal text, above 0 and at most 4 decimal places. */
  private static BigDecimal price(String value) {
    String tidy = value.strip();
    if (!PRICE_TEXT.matcher(tidy).matches()) {
      throw new DomainException(
          "maxPrice must be a plain number above 0 with at most 4 decimals, like 12.50.");
    }
    BigDecimal price = new BigDecimal(tidy);
    if (price.signum() <= 0) {
      throw new DomainException(
          "maxPrice must be a plain number above 0 with at most 4 decimals, like 12.50.");
    }
    return price;
  }

  private static String text(String value, String field, int max) {
    String tidy = value.strip();
    if (tidy.length() > max) {
      throw new DomainException(field + " must be at most " + max + " characters.");
    }
    if (tidy.codePoints().anyMatch(Character::isISOControl)) {
      throw new DomainException(field + " can't contain control characters.");
    }
    return tidy;
  }
}
