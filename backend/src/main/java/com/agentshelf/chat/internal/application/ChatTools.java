package com.agentshelf.chat.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.agentgateway.MarketCategory;
import com.agentshelf.agentgateway.MarketProduct;
import com.agentshelf.agentgateway.MarketProductDetails;
import com.agentshelf.agentgateway.MarketSearch;
import com.agentshelf.agentgateway.MarketplaceReader;
import com.agentshelf.chat.internal.domain.SuggestedItem;
import com.agentshelf.chat.internal.model.ChatModel.ToolCall;
import com.agentshelf.chat.internal.model.ChatModel.ToolResult;
import com.agentshelf.chat.internal.model.ChatModel.ToolSpec;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The tools the model may ask for. They read the marketplace; one shows a suggested request under
 * the answer, which changes nothing and asks nobody. Their input is written by the model, so every
 * value is checked here or by the marketplace; what a product may show is decided there. Products
 * are named by a number, so the model can't make one up.
 */
@Component
class ChatTools {

  static final String SEARCH = "search_products";
  static final String CATEGORIES = "list_categories";
  static final String PRODUCT = "get_product";
  static final String PRICE = "get_price";
  static final String SUGGEST = "suggest_request";

  /** Products of one search: enough to choose from, and cheap to read. */
  static final int SEARCH_SIZE = 8;

  /** Longest answer of a tool, so one product with endless text can't cost much. */
  static final int MAX_RESULT = 12_000;

  private static final int MAX_DESCRIPTION = 1_500;
  private static final int MAX_FIELDS = 15;
  private static final int MAX_CHOICES = 15;
  private static final int MAX_VALUE = 200;

  private static final Map<String, Object> PRODUCT_NUMBER =
      Map.of("type", "string", "description", "The product's number, like p3");

  private static final Map<String, Object> QUANTITY =
      Map.of("type", "integer", "minimum", 1, "maximum", PriceCalculator.MAX_QUANTITY);

  private static final List<ToolSpec> FOR_BUYERS =
      List.of(
          new ToolSpec(
              SEARCH,
              "Find products of all listed suppliers. Needs a query, a category or a place."
                  + " Everything given must match. Returns the best "
                  + SEARCH_SIZE
                  + " and how many there are in all.",
              ordered(
                  "query",
                  Map.of("type", "string", "description", "One to three words"),
                  "category",
                  Map.of(
                      "type",
                      "string",
                      "description",
                      "A name from list_categories. Includes its subcategories"),
                  "maxPrice",
                  Map.of("type", "string", "description", "Highest price of one unit, like 12.50"),
                  "currency",
                  Map.of("type", "string", "description", "Needed with maxPrice, like USD"),
                  "filters",
                  Map.of(
                      "type",
                      "object",
                      "description",
                      "Values by field key of the category: a value, a list of them (any), or"
                          + " {\"min\": .., \"max\": ..}. Needs a category"),
                  "latitude",
                  Map.of("type", "number"),
                  "longitude",
                  Map.of("type", "number"),
                  "radiusKm",
                  Map.of("type", "number", "description", "1 to 500")),
              List.of()),
          new ToolSpec(
              CATEGORIES,
              "List the categories, with the fields products can be filtered by.",
              Map.of(),
              List.of()),
          new ToolSpec(
              PRODUCT,
              "Read everything about one product: description, fields, quantity prices, delivery"
                  + " areas.",
              Map.of("product", PRODUCT_NUMBER),
              List.of("product")),
          new ToolSpec(
              PRICE,
              "What a quantity of one product costs.",
              ordered("product", PRODUCT_NUMBER, "quantity", QUANTITY),
              List.of("product", "quantity")),
          new ToolSpec(
              SUGGEST,
              "Show the buyer a request for quotes under your answer. Nothing is sent: the buyer"
                  + " checks it and sends it themselves. Calling it again replaces it.",
              Map.of(
                  "items",
                  Map.of(
                      "type",
                      "array",
                      "maxItems",
                      SuggestedItem.MAX_ITEMS,
                      "items",
                      Map.of(
                          "type",
                          "object",
                          "properties",
                          ordered("product", PRODUCT_NUMBER, "quantity", QUANTITY),
                          "required",
                          List.of("product", "quantity")))),
              List.of("items")));

  /** Without anything about prices, which visitors don't see. */
  private static final List<ToolSpec> FOR_VISITORS =
      FOR_BUYERS.stream()
          .filter(tool -> !tool.name().equals(PRICE))
          .map(tool -> tool.name().equals(SEARCH) ? withoutPrice(tool) : tool)
          .toList();

  private final MarketplaceReader marketplace;
  private final JsonMapper json;

  ChatTools(MarketplaceReader marketplace, JsonMapper json) {
    this.marketplace = marketplace;
    this.json = json;
  }

  static List<ToolSpec> specs(MarketAudience audience) {
    return switch (audience) {
      case BUYER -> FOR_BUYERS;
      case VISITOR, SHOPPER -> FOR_VISITORS;
    };
  }

  private static ToolSpec withoutPrice(ToolSpec tool) {
    Map<String, Object> properties = new LinkedHashMap<>(tool.properties());
    properties.keySet().removeAll(List.of("maxPrice", "currency"));
    return new ToolSpec(tool.name(), tool.description(), properties, tool.required());
  }

  /** Runs one tool. A refused input becomes a failed result that tells the model why. */
  ToolResult run(ToolCall call, FoundProducts found, MarketAudience audience) {
    try {
      Object answer =
          switch (call.tool()) {
            case SEARCH -> search(call.input(), found, audience);
            case CATEGORIES -> categories(audience);
            case PRODUCT -> product(found.id(text(call.input(), "product")), audience);
            case PRICE -> price(call.input(), found, audience);
            case SUGGEST -> suggest(call.input(), found);
            default -> throw new DomainException("There is no tool with this name.");
          };
      String content = json.writeValueAsString(answer);
      if (content.length() > MAX_RESULT) {
        throw new DomainException("That is too much to read. Ask for something smaller.");
      }
      return new ToolResult(call.id(), content, false);
    } catch (DomainException | NotFoundException e) {
      return new ToolResult(call.id(), String.valueOf(e.getMessage()), true);
    }
  }

  private Object price(
      Map<String, @Nullable Object> input, FoundProducts found, MarketAudience audience) {
    if (audience == MarketAudience.VISITOR) {
      throw new DomainException("Prices are shown after signing in.");
    }
    return marketplace.price(found.id(text(input, "product")), quantity(input));
  }

  private Object search(
      Map<String, @Nullable Object> input, FoundProducts found, MarketAudience audience) {
    MarketplaceReader.Found result =
        marketplace.search(
            audience,
            new MarketSearch(
                text(input, "query"),
                text(input, "category"),
                text(input, "maxPrice"),
                text(input, "currency"),
                filters(input.get("filters")),
                number(input, "latitude"),
                number(input, "longitude"),
                number(input, "radiusKm")),
            SEARCH_SIZE);
    return Map.of(
        "total",
        result.total(),
        "products",
        result.products().stream().map(p -> described(p, found.number(p.id()), audience)).toList());
  }

  /** A product as the model reads it in a search and in earlier answers. */
  static Map<String, Object> described(MarketProduct p, int number, MarketAudience audience) {
    Map<String, Object> described = new LinkedHashMap<>();
    described.put("product", "p" + number);
    described.put("name", p.name());
    put(described, "category", p.category());
    put(described, "unit", p.unit());
    MarketProduct.Amount price = p.fromPrice();
    described.put(
        "fromPrice", price == null ? noPrice(audience) : price.amount() + " " + price.currency());
    put(described, "inStock", p.inStock());
    put(described, "minOrderQty", p.minOrderQty());
    put(described, "distanceKm", p.distanceKm());
    described.put("supplier", p.seller().name());
    put(described, "city", p.seller().city());
    return described;
  }

  private static String noPrice(MarketAudience audience) {
    return audience == MarketAudience.VISITOR ? "after signing in" : "by quote only";
  }

  private Object categories(MarketAudience audience) {
    return marketplace.categories(audience).stream()
        .map(c -> {
          Map<String, Object> category = new LinkedHashMap<>();
          category.put("name", c.name());
          put(category, "parent", c.parent());
          category.put("products", c.products());
          category.put(
              "fields", c.fields().stream().limit(MAX_FIELDS).map(ChatTools::field).toList());
          return category;
        })
        .toList();
  }

  private static Map<String, Object> field(MarketCategory.Field f) {
    Map<String, Object> field = new LinkedHashMap<>();
    field.put("key", f.key());
    field.put("label", f.label());
    field.put("type", f.type());
    put(field, "unit", f.unit());
    if (!f.choices().isEmpty()) {
      field.put("choices", f.choices().stream().limit(MAX_CHOICES).toList());
    }
    return field;
  }

  private Object product(UUID id, MarketAudience audience) {
    MarketProductDetails p = marketplace.product(audience, id);
    Map<String, Object> described = new LinkedHashMap<>();
    described.put("name", p.name());
    described.put("sku", p.sku());
    put(described, "description", cut(p.description(), MAX_DESCRIPTION));
    put(described, "category", p.category());
    put(described, "unit", p.unit());
    described.put("basePrice", p.basePrice() == null ? noPrice(audience) : p.basePrice());
    described.put("quantityPrices", p.quantityPrices());
    put(described, "inStock", p.inStock());
    put(described, "minOrderQty", p.minOrderQty());
    described.put(
        "fields",
        p.fields().stream()
            .limit(MAX_FIELDS)
            .map(f -> {
              Map<String, Object> field = new LinkedHashMap<>();
              field.put("label", f.label());
              put(field, "unit", f.unit());
              field.put("value", String.valueOf(cut(String.valueOf(f.value()), MAX_VALUE)));
              return field;
            })
            .toList());
    put(described, "place", p.place());
    MarketProduct.Seller seller = p.seller();
    put(described, "supplier", seller == null ? null : seller.name());
    described.put("deliveryAreas", p.deliveryAreas().isEmpty() ? "not limited" : p.deliveryAreas());
    return described;
  }

  private static Object suggest(Map<String, @Nullable Object> input, FoundProducts found) {
    if (!(input.get("items") instanceof List<?> given)) {
      throw new DomainException("items must be a list of products and quantities.");
    }
    List<SuggestedItem> items = new ArrayList<>();
    for (Object entry : given) {
      if (!(entry instanceof Map<?, ?> raw)) {
        throw new DomainException("Each item needs a product and a quantity.");
      }
      Map<String, @Nullable Object> item = new LinkedHashMap<>();
      raw.forEach((key, value) -> item.put(String.valueOf(key), value));
      items.add(new SuggestedItem(found.known(text(item, "product")), quantity(item)));
    }
    found.suggest(items);
    return Map.of("shown", true, "sent", false);
  }

  private static void put(Map<String, Object> target, String key, @Nullable Object value) {
    if (value != null) {
      target.put(key, value);
    }
  }

  private static @Nullable String cut(@Nullable String text, int max) {
    return text == null || text.length() <= max ? text : text.substring(0, max) + "…";
  }

  private static @Nullable String text(Map<String, @Nullable Object> input, String name) {
    Object value = input.get(name);
    if (value instanceof Number number) {
      return new BigDecimal(number.toString()).toPlainString();
    }
    return value == null || String.valueOf(value).isBlank() ? null : String.valueOf(value);
  }

  private static @Nullable Double number(Map<String, @Nullable Object> input, String name) {
    Object value = input.get(name);
    if (value == null) {
      return null;
    }
    if (value instanceof Number number) {
      return number.doubleValue();
    }
    throw new DomainException(name + " must be a number.");
  }

  private static int quantity(Map<String, @Nullable Object> input) {
    if (input.get("quantity") instanceof Number number
        && number.doubleValue() == number.intValue()) {
      return number.intValue();
    }
    throw new DomainException("quantity must be a whole number.");
  }

  private static @Nullable Map<String, @Nullable Object> filters(@Nullable Object value) {
    if (value == null) {
      return null;
    }
    if (!(value instanceof Map<?, ?> given)) {
      throw new DomainException("filters must be an object of field keys and values.");
    }
    Map<String, @Nullable Object> filters = new LinkedHashMap<>();
    given.forEach((key, entry) -> filters.put(String.valueOf(key), entry));
    return filters.isEmpty() ? null : filters;
  }

  private static Map<String, Object> ordered(Object... pairs) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      map.put((String) pairs[i], pairs[i + 1]);
    }
    return map;
  }
}
