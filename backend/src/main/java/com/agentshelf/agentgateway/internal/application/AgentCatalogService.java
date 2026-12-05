package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductDetails;
import com.agentshelf.catalog.ProductSummary;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.rules.PriceQuote;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.math.BigDecimal;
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
  private static final String NOT_FOUND = "Product not found.";
  private static final Pattern PRICE_TEXT = Pattern.compile("\\d{1,12}(\\.\\d{1,4})?");

  private final CatalogApi catalog;
  private final PriceCalculator calculator;

  AgentCatalogService(CatalogApi catalog, PriceCalculator calculator) {
    this.catalog = catalog;
    this.calculator = calculator;
  }

  /**
   * Active products whose SKU, name or category contain every word of {@code query}, optionally in
   * exactly one category and with a price for one unit of at most {@code maxPrice}, each with its
   * base price and the lowest price its quantity prices reach.
   *
   * @throws DomainException if an input is out of range (the message is safe to show to the agent)
   */
  @Transactional(readOnly = true)
  public SearchResult search(
      AgentPrincipal agent,
      String query,
      @Nullable String category,
      @Nullable String maxPrice,
      @Nullable Integer page,
      @Nullable Integer size) {
    String text = text(query, "query", MAX_QUERY, true);
    String exactCategory = category == null ? "" : text(category, "category", MAX_CATEGORY, false);
    BigDecimal ceiling = maxPrice == null ? null : price(maxPrice);
    int pageNumber = page == null ? 0 : page;
    int pageSize = size == null ? DEFAULT_SIZE : size;
    if (pageNumber < 0 || pageNumber > MAX_PAGE) {
      throw new DomainException("page must be between 0 and " + MAX_PAGE + ".");
    }
    if (pageSize < 1 || pageSize > MAX_SIZE) {
      throw new DomainException("size must be between 1 and " + MAX_SIZE + ".");
    }

    UUID supplierId = agent.onlySupplier();
    Page<ProductSummary> found =
        catalog.searchProducts(
            supplierId,
            text,
            exactCategory.isEmpty() ? null : exactCategory,
            ceiling,
            pageNumber,
            pageSize);
    Map<UUID, Money> bases = new LinkedHashMap<>();
    found.forEach(p -> bases.put(p.id(), p.price()));
    Map<UUID, Money> from = calculator.fromPrices(supplierId, bases);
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
                    p.inStock()))
            .toList();
    return new SearchResult(
        hits, found.getNumber(), found.getSize(), found.getTotalElements(), found.getTotalPages());
  }

  /**
   * One active product in full, with its quantity prices as a buyer gets them.
   *
   * @throws DomainException if there is no such active product of the agent's supplier
   */
  @Transactional(readOnly = true)
  public ProductDetail product(AgentPrincipal agent, String productId) {
    UUID supplierId = agent.onlySupplier();
    ProductDetails p = activeProduct(supplierId, productId);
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
        p.stockQty() > 0);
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
      throw new DomainException(NOT_FOUND);
    }
  }

  private ProductDetails activeProduct(UUID supplierId, String productId) {
    return catalog
        .activeProductDetails(supplierId, productId(productId))
        .orElseThrow(() -> new DomainException(NOT_FOUND));
  }

  /** A malformed ID looks the same as an unknown one: an agent learns nothing from the answer. */
  private static UUID productId(String value) {
    try {
      return UUID.fromString(value.strip());
    } catch (IllegalArgumentException e) {
      throw new DomainException(NOT_FOUND);
    }
  }

  private static int quantity(@Nullable Integer quantity) {
    if (quantity == null || quantity < 1 || quantity > PriceCalculator.MAX_QUANTITY) {
      throw new DomainException(
          "quantity must be a whole number between 1 and " + PriceCalculator.MAX_QUANTITY + ".");
    }
    return quantity;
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

  private static String text(String value, String field, int max, boolean required) {
    String tidy = value.strip();
    if (required && tidy.isEmpty()) {
      throw new DomainException(field + " must not be empty.");
    }
    if (tidy.length() > max) {
      throw new DomainException(field + " must be at most " + max + " characters.");
    }
    if (tidy.codePoints().anyMatch(Character::isISOControl)) {
      throw new DomainException(field + " can't contain control characters.");
    }
    return tidy;
  }
}
