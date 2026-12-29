package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Checks what an agent sent: untrusted text and numbers. Every message is safe to show to the
 * agent.
 */
final class AgentInputs {

  static final int MAX_QUERY = 200;
  static final int MAX_CATEGORY = 100;
  static final int MAX_RADIUS_KM = 500;

  private static final Pattern PRICE_TEXT = Pattern.compile("\\d{1,12}(\\.\\d{1,4})?");

  private AgentInputs() {}

  /** The words, category, price, filters and place of a search; at least one must narrow it. */
  static CatalogSearch search(SearchRequest request) {
    String text = request.query() == null ? "" : text(request.query(), "query", MAX_QUERY);
    String category =
        request.category() == null ? "" : text(request.category(), "category", MAX_CATEGORY);
    BigDecimal ceiling = request.maxPrice() == null ? null : price(request.maxPrice(), "maxPrice");
    CatalogSearch.Near near = near(request);
    if (text.isEmpty() && category.isEmpty() && near == null) {
      throw new DomainException(
          "query must not be empty, unless you search in a category or near a place.");
    }
    return new CatalogSearch(
        text.isEmpty() ? null : text,
        category.isEmpty() ? null : category,
        ceiling,
        request.filters() == null ? Map.of() : request.filters(),
        near);
  }

  /** A malformed ID looks the same as an unknown one: an agent learns nothing from the answer. */
  static UUID productId(@Nullable String value) {
    try {
      return UUID.fromString(value == null ? "" : value.strip());
    } catch (IllegalArgumentException e) {
      throw new ProductNotFoundException();
    }
  }

  static UUID supplierId(@Nullable String value) {
    try {
      return UUID.fromString(value == null ? "" : value.strip());
    } catch (IllegalArgumentException e) {
      throw new SupplierNotFoundException();
    }
  }

  /** A malformed ID looks the same as an unknown one, as for products. */
  static UUID quoteId(@Nullable String value) {
    try {
      return UUID.fromString(value == null ? "" : value.strip());
    } catch (IllegalArgumentException e) {
      throw new QuoteNotFoundException();
    }
  }

  static List<QuoteItemInput> items(@Nullable List<QuoteItemInput> items) {
    if (items == null || items.isEmpty() || items.size() > PriceCalculator.MAX_ORDER_LINES) {
      throw new DomainException(
          "items must have 1 to " + PriceCalculator.MAX_ORDER_LINES + " products.");
    }
    return items;
  }

  static int quantity(@Nullable Integer quantity) {
    if (quantity == null || quantity < 1 || quantity > PriceCalculator.MAX_QUANTITY) {
      throw new DomainException(
          "quantity must be a whole number between 1 and " + PriceCalculator.MAX_QUANTITY + ".");
    }
    return quantity;
  }

  static int page(@Nullable Integer page, int max) {
    int number = page == null ? 0 : page;
    if (number < 0 || number > max) {
      throw new DomainException("page must be between 0 and " + max + ".");
    }
    return number;
  }

  static int size(@Nullable Integer size, int standard, int max) {
    int chosen = size == null ? standard : size;
    if (chosen < 1 || chosen > max) {
      throw new DomainException("size must be between 1 and " + max + ".");
    }
    return chosen;
  }

  static @Nullable BigDecimal rounded(@Nullable Double km) {
    return km == null ? null : BigDecimal.valueOf(km).setScale(1, RoundingMode.HALF_UP);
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

  /** A price for one unit as plain decimal text, above 0 and at most 4 decimal places. */
  static BigDecimal price(String value, String field) {
    String tidy = value.strip();
    if (PRICE_TEXT.matcher(tidy).matches()) {
      BigDecimal price = new BigDecimal(tidy);
      if (price.signum() > 0) {
        return price;
      }
    }
    throw new DomainException(
        field + " must be a plain number above 0 with at most 4 decimals, like 12.50.");
  }

  static String currency(String value) {
    String code = value.strip().toUpperCase(Locale.ROOT);
    if (!CurrencyCode.isValid(code)) {
      throw new DomainException("currency must be a three-letter code like USD.");
    }
    return code;
  }

  static String text(String value, String field, int max) {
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
