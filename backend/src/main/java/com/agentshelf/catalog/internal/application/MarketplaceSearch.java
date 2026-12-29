package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.catalog.CategoryInfo;
import com.agentshelf.catalog.MarketplaceCategory;
import com.agentshelf.catalog.MarketplaceChoice;
import com.agentshelf.catalog.MarketplaceProduct;
import com.agentshelf.catalog.MarketplaceScope;
import com.agentshelf.catalog.ProductDetails;
import com.agentshelf.catalog.ProductProfile;
import com.agentshelf.catalog.SearchSuggestions;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductLocation;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.SqlTypeValue;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Searches several suppliers at once for strangers (ADR 0027). Every query is limited to the
 * suppliers in the scope, and hidden values take no part in it: no price filter on a supplier who
 * hides prices, no distance to a hidden location, no filter or word match on a private field.
 */
@Service
public class MarketplaceSearch {

  /** Categories of one name whose fields are described: those with the most products. */
  private static final int DESCRIBED_CATEGORIES = 20;

  static final Duration TIME_LIMIT = Duration.ofSeconds(2);

  private static final int SUGGESTED_CATEGORIES = 3;
  private static final int SUGGESTED_PRODUCTS = 7;

  /** Of a word many products have, this many are enough to choose the suggestions from. */
  private static final int SUGGESTED_FROM = 500;

  private static final int DESCRIBED_FIELDS = 50;
  private static final int DESCRIBED_CHOICES = 100;

  private static final String POINT =
      "cast(ST_SetSRID(ST_MakePoint(cast(:longitude as float8), cast(:latitude as float8)), 4326)"
          + " as geography)";

  private final JdbcClient jdbc;
  private final CategoryRepository categories;
  private final ProductRepository products;

  MarketplaceSearch(JdbcClient jdbc, CategoryRepository categories, ProductRepository products) {
    this.jdbc = jdbc;
    this.categories = categories;
    this.products = products;
  }

  public Page<MarketplaceProduct> search(
      MarketplaceScope scope, CatalogSearch query, MarketplaceChoice choice, int page, int size) {
    PageRequest pageable = PageRequest.of(page, size);
    if (scope.suppliers().isEmpty()) {
      return Page.empty(pageable);
    }
    limitQueries();
    Matches matches = matches(scope, query, choice);
    if (matches == null) {
      return Page.empty(pageable);
    }
    CatalogSearch.Near near = query.near();
    // Suppliers take turns inside each group: everyone's best match, then everyone's second.
    String published = "in_name DESC, in_stock DESC, turn, tie, id";
    String order =
        switch (choice.order()) {
          case BEST_MATCH -> near != null && !matches.hasWords() ? "distance, tie, id" : published;
          case PRICE_LOW -> "price ASC NULLS LAST, " + published;
          case PRICE_HIGH -> "price DESC NULLS LAST, " + published;
          case NEWEST -> "created_at DESC, tie, id";
        };
    record Row(MarketplaceProduct product, long total) {}
    List<Row> rows =
        jdbc.sql(
                matches.sql()
                    + """
                    , ranked AS (
                        SELECT m.*, count(*) OVER () AS total, row_number() OVER (
                            PARTITION BY supplier_id, in_name, in_stock ORDER BY tie, id) AS turn
                        FROM matches m
                    ), page AS (
                        SELECT * FROM ranked ORDER BY %1$s LIMIT :size OFFSET :skip
                    ), chosen AS (
                        -- Numbered after the page is cut: all matches need not be sorted for it.
                        SELECT page.*, row_number() OVER (ORDER BY %1$s) AS place FROM page
                    )
                    SELECT p.supplier_id, p.id, p.sku, p.name, p.category, p.unit, p.price_amount,
                           p.price_currency, p.stock_qty > 0 AS in_stock,
                           p.min_order_qty, c.distance, c.total
                    FROM chosen c JOIN catalog.product p ON p.id = c.id
                    ORDER BY c.place
                    """
                        .formatted(order))
            .params(matches.params())
            .param("size", size)
            .param("skip", pageable.getOffset())
            .query((rs, i) -> {
              Double metres = rs.getObject("distance", Double.class);
              return new Row(
                  shown(scope, rs, metres == null ? null : metres / 1000), rs.getLong("total"));
            })
            .list();
    long total =
        !rows.isEmpty()
            ? rows.getFirst().total()
            : page == 0
                ? 0
                : jdbc.sql(matches.sql() + "SELECT count(*) FROM matches")
                    .params(matches.params())
                    .query(Long.class)
                    .single();
    return new PageImpl<>(rows.stream().map(Row::product).toList(), pageable, total);
  }

  public List<MarketplaceProduct> products(MarketplaceScope scope, Collection<UUID> ids) {
    if (scope.suppliers().isEmpty() || ids.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT supplier_id, id, sku, name, category, unit, price_amount, price_currency,
                   stock_qty > 0 AS in_stock, min_order_qty
            FROM catalog.product
            WHERE id = ANY(:ids) AND supplier_id = ANY(:suppliers) AND status = 'ACTIVE'
            """)
        .param("ids", uuids(ids))
        .param("suppliers", uuids(scope.suppliers()))
        .query((rs, i) -> shown(scope, rs, null))
        .list();
  }

  /** Each supplier's newest active products (index product_supplier_newest_ix). */
  public List<MarketplaceProduct> newest(MarketplaceScope scope, int perSupplier) {
    if (scope.suppliers().isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT p.*
            FROM unnest(:suppliers) AS s(id) CROSS JOIN LATERAL (
                SELECT supplier_id, id, sku, name, category, unit, price_amount, price_currency,
                       stock_qty > 0 AS in_stock, min_order_qty
                FROM catalog.product
                WHERE supplier_id = s.id AND status = 'ACTIVE'
                ORDER BY created_at DESC, id
                LIMIT :size
            ) p
            """)
        .param("suppliers", uuids(scope.suppliers()))
        .param("size", perSupplier)
        .query((rs, i) -> shown(scope, rs, null))
        .list();
  }

  /**
   * Every word but the last has to be in the name; the last one, still being typed, has to start a
   * word of it. Names that start with the text come first, then those of most products.
   */
  public SearchSuggestions suggest(MarketplaceScope scope, String typed) {
    String text = typed.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    if (scope.suppliers().isEmpty() || text.isEmpty()) {
      return SearchSuggestions.NONE;
    }
    List<String> words = new ArrayList<>(ProductSearch.words(text));
    String[] typedWords = text.split("\\s+");
    String last = typedWords[typedWords.length - 1];
    Map<String, Object> params = new LinkedHashMap<>();
    params.put("suppliers", uuids(scope.suppliers()));
    params.put("start", ProductSearch.escaped(text) + "%");
    List<String> conditions = new ArrayList<>();
    for (int i = 0; i < words.size(); i++) {
      params.put("word" + i, words.get(i));
      // Exactly the indexed expression (product_name_trgm_ix, V9).
      conditions.add("lower(name) LIKE :word" + i);
    }
    // "pipes for": a search leaves the small word out, so it may be missing here too.
    if (typedWords.length == 1 || !ProductSearch.FILLERS.contains(last)) {
      params.put("last", startOfWord(last));
      conditions.add("lower(name) LIKE :lastAnywhere AND lower(name) ~ :last");
      params.put("lastAnywhere", "%" + ProductSearch.escaped(last) + "%");
    }
    String matching = String.join(" AND ", conditions);
    limitQueries();
    List<String> categoryNames =
        jdbc.sql(
                """
                SELECT min(name) AS name
                FROM catalog.category c
                WHERE supplier_id = ANY(:suppliers) AND %s
                  AND EXISTS (SELECT 1 FROM catalog.product p
                              WHERE p.category_id = c.id AND p.status = 'ACTIVE')
                GROUP BY lower(name)
                ORDER BY lower(name) LIKE :start DESC, count(*) DESC, lower(name)
                LIMIT :size
                """
                    .formatted(matching))
            .params(params)
            .param("size", SUGGESTED_CATEGORIES)
            .query((rs, i) -> rs.getString("name"))
            .list();
    List<String> productNames =
        jdbc.sql(
                """
                WITH found AS (
                    SELECT regexp_replace(trim(name), '\\s+', ' ', 'g') AS name
                    FROM catalog.product
                    WHERE supplier_id = ANY(:suppliers) AND status = 'ACTIVE' AND %s
                      -- Longer names can't be searched for.
                      AND length(name) <= 100
                      AND cardinality(regexp_split_to_array(trim(name), '\\s+')) <= 8
                    LIMIT :from
                )
                SELECT min(name) AS name
                FROM found
                GROUP BY lower(name)
                ORDER BY lower(name) LIKE :start DESC, count(*) DESC, length(lower(name)), lower(name)
                LIMIT :size
                """
                    .formatted(matching))
            .params(params)
            .param("from", SUGGESTED_FROM)
            .param("size", SUGGESTED_PRODUCTS)
            .query((rs, i) -> rs.getString("name"))
            .list();
    return new SearchSuggestions(categoryNames, productNames);
  }

  /** A pattern for this text at the start of a word. Every sign in it only matches itself. */
  private static String startOfWord(String text) {
    String literal = SIGN.matcher(text).replaceAll("\\\\$0");
    return Character.isLetterOrDigit(text.codePointAt(0)) ? "\\m" + literal : literal;
  }

  private static final Pattern SIGN = Pattern.compile("[\\p{ASCII}&&[^A-Za-z0-9]]");

  public List<String> currencies(MarketplaceScope scope) {
    if (scope.pricesShown().isEmpty()) {
      return List.of();
    }
    limitQueries();
    return jdbc.sql(
            """
            SELECT DISTINCT price_currency FROM catalog.product
            WHERE supplier_id = ANY(:suppliers) AND status = 'ACTIVE'
            ORDER BY price_currency
            """)
        .param("suppliers", uuids(scope.pricesShown()))
        .query((rs, i) -> rs.getString("price_currency"))
        .list();
  }

  /** The product in this row, without its price if the supplier hides prices. */
  private static MarketplaceProduct shown(
      MarketplaceScope scope, ResultSet rs, @Nullable Double distanceKm) throws SQLException {
    UUID supplierId = rs.getObject("supplier_id", UUID.class);
    return new MarketplaceProduct(
        supplierId,
        rs.getObject("id", UUID.class),
        rs.getString("sku"),
        rs.getString("name"),
        rs.getString("category"),
        rs.getString("unit"),
        scope.pricesShown().contains(supplierId)
            ? new Money(
                rs.getBigDecimal("price_amount"), new CurrencyCode(rs.getString("price_currency")))
            : null,
        rs.getBoolean("in_stock"),
        rs.getObject("min_order_qty", Integer.class),
        distanceKm);
  }

  /** The matching products as a common table expression called {@code matches}. */
  private record Matches(String sql, Map<String, Object> params, boolean hasWords) {}

  /** Null when nothing can match, such as an unknown category. */
  private @Nullable Matches matches(
      MarketplaceScope scope, CatalogSearch query, MarketplaceChoice choice) {
    Map<String, Object> params = new LinkedHashMap<>();
    List<String> where = new ArrayList<>();
    Set<UUID> suppliers = new HashSet<>(scope.suppliers());
    where.add("p.supplier_id = ANY(:suppliers)");
    where.add("p.status = 'ACTIVE'");

    String text = query.text();
    List<String> words = text == null || text.isBlank() ? List.of() : ProductSearch.words(text);
    List<String> inName = new ArrayList<>();
    for (int i = 0; i < words.size(); i++) {
      params.put("word" + i, words.get(i));
      where.add("p.public_text LIKE :word" + i);
      inName.add("lower(p.name) LIKE :word" + i);
    }

    String category = query.category();
    if (category != null && !category.isBlank()) {
      String condition = category(scope, category.strip(), query.filters(), params);
      if (condition == null) {
        return null;
      }
      where.add(condition);
    } else if (!query.filters().isEmpty()) {
      throw new DomainException("Choose a category to filter by its fields.", "category");
    }

    boolean byPrice =
        choice.order() == MarketplaceChoice.Order.PRICE_LOW
            || choice.order() == MarketplaceChoice.Order.PRICE_HIGH;
    boolean limited = query.maxPrice() != null || choice.minPrice() != null;
    if (limited || byPrice) {
      if (choice.currency() == null) {
        throw new DomainException("Give the currency of the prices, like USD.", "currency");
      }
      params.put("currency", choice.currency());
    }
    if (limited) {
      suppliers.retainAll(scope.pricesShown());
      where.add("p.price_currency = :currency");
    }
    if (query.maxPrice() != null) {
      params.put("maxPrice", query.maxPrice());
      where.add("p.price_amount <= :maxPrice");
    }
    if (choice.minPrice() != null) {
      params.put("minPrice", choice.minPrice());
      where.add("p.price_amount >= :minPrice");
    }
    if (choice.inStockOnly()) {
      suppliers.retainAll(scope.stockShown());
      where.add("p.stock_qty > 0");
    }
    // A hidden price takes no part in the order.
    String price = "cast(NULL as numeric)";
    if (byPrice) {
      params.put("priced", uuids(scope.pricesShown()));
      price =
          "CASE WHEN p.supplier_id = ANY(:priced) AND p.price_currency = :currency"
              + " THEN p.price_amount END";
    }

    String distance = "cast(NULL as float8)";
    CatalogSearch.Near near = query.near();
    if (near != null) {
      suppliers.retainAll(scope.locationsShown());
      params.put("longitude", near.longitude());
      params.put("latitude", near.latitude());
      params.put("metres", near.radiusKm() * 1000);

      where.add("ST_DWithin(p.location, " + POINT + ", cast(:metres as float8))");
      distance = "ST_Distance(p.location, " + POINT + ")";
    }

    params.put("suppliers", uuids(suppliers));
    params.put("stocked", uuids(scope.stockShown()));
    // A mix of the product and the day: the same all day, so pages fit together, and no one is
    // always first. PostgreSQL's own hash is far quicker than md5 over a whole catalog.
    params.put("day", LocalDate.now(ZoneOffset.UTC).toEpochDay());
    String sql =
        """
        WITH matches AS (
            SELECT p.id, p.supplier_id, p.created_at, %s AS in_name, %s AS distance,
                   -- Where stock is hidden, every product counts the same.
                   p.stock_qty > 0 OR p.supplier_id <> ALL(:stocked) AS in_stock,
                   %s AS price, uuid_hash_extended(p.id, :day) AS tie
            FROM catalog.product p
            WHERE %s
        )
        """
            .formatted(
                inName.isEmpty() ? "false" : String.join(" AND ", inName),
                distance,
                price,
                String.join("\n  AND ", where));
    return new Matches(sql, params, !words.isEmpty());
  }

  /**
   * Products of the categories with this name. With filters, each supplier's category checks them
   * against its own public fields, and those that don't accept them are left out. Null when no
   * listed supplier has the category.
   */
  private @Nullable String category(
      MarketplaceScope scope,
      String name,
      Map<String, ? extends @Nullable Object> filters,
      Map<String, Object> params) {
    List<Category> named = categories.named(scope.suppliers(), name);
    if (named.isEmpty()) {
      if (filters.isEmpty()) {
        return null;
      }
      throw new DomainException("There is no category with this name.", "category");
    }
    if (filters.isEmpty()) {
      params.put("categories", uuids(named.stream().map(Category::id).toList()));
      return "p.category_id = ANY(:categories)";
    }
    if (filters.size() > AttributeFilters.MAX_FILTERS) {
      throw new DomainException(
          "Filter on at most " + AttributeFilters.MAX_FILTERS + " fields at once.", "filters");
    }
    Map<List<AttributeFilter>, List<UUID>> accepting = new LinkedHashMap<>();
    for (Category category : named) {
      try {
        accepting
            .computeIfAbsent(
                AttributeFilters.parse(category.name(), filters, publicFields(category)),
                f -> new ArrayList<>())
            .add(category.id());
      } catch (DomainException e) {
        // This supplier's category has no such public field, or the value doesn't fit it.
        continue;
      }
    }
    if (accepting.isEmpty()) {
      throw new DomainException(noneAccepts(name, named), "filters");
    }
    List<String> groups = new ArrayList<>();
    accepting.forEach((parsed, ids) -> {
      String key = "group" + groups.size();
      params.put(key, uuids(ids));
      List<String> all = new ArrayList<>();
      all.add("p.category_id = ANY(:" + key + ")");
      for (int i = 0; i < parsed.size(); i++) {
        all.add(condition(parsed.get(i), key + "_" + i, params));
      }
      groups.add("(" + String.join(" AND ", all) + ")");
    });
    return "(" + String.join(" OR ", groups) + ")";
  }

  private static String condition(AttributeFilter filter, String key, Map<String, Object> params) {
    return switch (filter) {
      case AttributeFilter.ContainsAny any -> {
        List<String> options = new ArrayList<>();
        for (int i = 0; i < any.json().size(); i++) {
          params.put(key + "_" + i, any.json().get(i));
          options.add("p.attributes @> cast(:" + key + "_" + i + " as jsonb)");
        }
        yield "(" + String.join(" OR ", options) + ")";
      }
      case AttributeFilter.TextEquals text -> {
        params.put(key + "_key", text.key());
        params.put(key + "_value", text.value());
        yield "lower(p.attributes ->> cast(:" + key + "_key as text)) = :" + key + "_value";
      }
      case AttributeFilter.Range range -> {
        params.put(key + "_path", range.path());
        params.put(key + "_vars", range.variables());
        yield "jsonb_path_exists(p.attributes, cast(:"
            + key
            + "_path as jsonpath), cast(:"
            + key
            + "_vars as jsonb))";
      }
    };
  }

  private static String noneAccepts(String name, List<Category> named) {
    String fields =
        merged(named).stream()
            .map(f -> f.key() + " (" + f.type() + ")")
            .collect(Collectors.joining(", "));
    String start = "No supplier in the category \"" + name + "\" accepts these filters. ";
    return fields.isEmpty()
        ? start + "It has no fields to filter by."
        : start + "Its fields are: " + fields + ". list_categories shows the choices.";
  }

  public Page<MarketplaceCategory> categories(MarketplaceScope scope, int page, int size) {
    PageRequest pageable = PageRequest.of(page, size);
    if (scope.suppliers().isEmpty()) {
      return Page.empty(pageable);
    }
    limitQueries();
    record Row(String name, long products, long suppliers, List<UUID> ids, long total) {}
    String names =
        """
        WITH used AS (
            SELECT category_id, count(*) AS products
            FROM catalog.product
            WHERE supplier_id = ANY(:suppliers) AND status = 'ACTIVE'
              AND category_id IS NOT NULL
            GROUP BY category_id
        )
        """;
    List<Row> rows =
        jdbc.sql(
                names
                    + """
                    SELECT mode() WITHIN GROUP (ORDER BY c.name) AS name,
                           sum(u.products) AS products, count(*) AS suppliers,
                           array_to_string(
                               (array_agg(c.id ORDER BY u.products DESC, c.id))[1\\:%d], ',') AS ids,
                           count(*) OVER () AS total
                    FROM used u JOIN catalog.category c ON c.id = u.category_id
                    GROUP BY lower(c.name)
                    ORDER BY lower(c.name)
                    LIMIT :size OFFSET :skip
                    """
                        .formatted(DESCRIBED_CATEGORIES))
            .param("suppliers", uuids(scope.suppliers()))
            .param("size", size)
            .param("skip", pageable.getOffset())
            .query((rs, i) ->
                new Row(
                    rs.getString("name"),
                    rs.getLong("products"),
                    rs.getLong("suppliers"),
                    Arrays.stream(rs.getString("ids").split(",")).map(UUID::fromString).toList(),
                    rs.getLong("total")))
            .list();
    if (rows.isEmpty()) {
      long total =
          page == 0
              ? 0
              : jdbc.sql(
                      names
                          + "SELECT count(DISTINCT lower(c.name)) FROM used u"
                          + " JOIN catalog.category c ON c.id = u.category_id")
                  .param("suppliers", uuids(scope.suppliers()))
                  .query(Long.class)
                  .single();
      return new PageImpl<>(List.of(), pageable, total);
    }
    Map<UUID, Category> loaded =
        categories
            .withFields(scope.suppliers(), rows.stream().flatMap(r -> r.ids().stream()).toList())
            .stream()
            .collect(Collectors.toMap(Category::id, Function.identity()));
    return new PageImpl<>(
        rows.stream()
            .map(r ->
                new MarketplaceCategory(
                    r.name(),
                    r.products(),
                    r.suppliers(),
                    merged(r.ids().stream().map(loaded::get).filter(c -> c != null).toList())))
            .toList(),
        pageable,
        rows.getFirst().total());
  }

  /** The public fields of these categories: one entry per key and type, with everyone's choices. */
  private static List<CategoryInfo.Field> merged(List<Category> named) {
    record Kind(String key, String type) {}
    Map<Kind, FieldDefinition> first = new LinkedHashMap<>();
    Map<Kind, Set<String>> choices = new LinkedHashMap<>();
    for (Category category : named) {
      for (FieldDefinition field : publicFields(category)) {
        Kind kind = new Kind(field.key(), field.type().name());
        first.putIfAbsent(kind, field);
        choices.computeIfAbsent(kind, k -> new LinkedHashSet<>()).addAll(field.choices());
      }
    }
    return first.entrySet().stream()
        .limit(DESCRIBED_FIELDS)
        .map(e ->
            new CategoryInfo.Field(
                e.getKey().key(),
                e.getValue().label(),
                e.getKey().type(),
                e.getValue().unit(),
                choices.getOrDefault(e.getKey(), Set.of()).stream()
                    .limit(DESCRIBED_CHOICES)
                    .toList()))
        .toList();
  }

  private static List<FieldDefinition> publicFields(Category category) {
    return category.fieldDefinitions().stream()
        .filter(FieldDefinition::marketplaceVisible)
        .toList();
  }

  public Optional<UUID> supplierOf(UUID productId) {
    return products.findById(productId).filter(Product::isActive).map(Product::supplierId);
  }

  public Optional<ProductProfile> product(UUID supplierId, UUID productId) {
    return products
        .findByIdAndSupplierId(productId, supplierId)
        .filter(Product::isActive)
        .map(p -> {
          UUID categoryId = p.categoryId();
          List<FieldDefinition> visible =
              categoryId == null
                  ? List.of()
                  : categories.withFields(List.of(supplierId), List.of(categoryId)).stream()
                      .flatMap(c -> publicFields(c).stream())
                      .toList();
          ProductLocation at = p.location();
          return new ProductProfile(
              new ProductDetails(
                  p.id(),
                  p.sku(),
                  p.name(),
                  p.description(),
                  p.category(),
                  p.unit(),
                  p.price(),
                  p.stockQty(),
                  p.minOrderQty()),
              FieldValuesView.of(visible, p),
              at == null
                  ? null
                  : new ProductProfile.Location(at.name(), at.latitude(), at.longitude()));
        });
  }

  /**
   * A real {@code uuid[]}. Sent as text and cast, PostgreSQL would read the list again for every
   * row.
   */
  private static SqlTypeValue uuids(Collection<UUID> ids) {
    return (statement, index, type, name) ->
        statement.setArray(
            index, statement.getConnection().createArrayOf("uuid", ids.toArray(UUID[]::new)));
  }

  /**
   * For this transaction: a time limit, so a few buyers can't hold every connection, plans made for
   * the values at hand, because one letter and a whole product name need different ones, and enough
   * memory to sort a large catalog without the disk.
   */
  private void limitQueries() {
    jdbc.sql(
            "SELECT set_config('statement_timeout', '"
                + TIME_LIMIT.toMillis()
                + "', true), set_config('plan_cache_mode', 'force_custom_plan', true),"
                + " set_config('work_mem', '16MB', true)")
        .query()
        .singleRow();
  }
}
