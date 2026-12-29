package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.CategoryInfo;
import com.agentshelf.catalog.MarketplaceCategory;
import com.agentshelf.catalog.MarketplaceFilter;
import com.agentshelf.catalog.MarketplaceMenuItem;
import com.agentshelf.catalog.MarketplaceScope;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The categories of several suppliers and what each can be narrowed by (ADR 0027 and 0039). Like
 * {@link MarketplaceSearch}, it reads only the suppliers in the scope and only public fields.
 */
@Service
public class MarketplaceBrowsing {

  /** Categories of one name whose fields are described: those with the most products. */
  private static final int DESCRIBED_CATEGORIES = 20;

  private static final int DESCRIBED_FIELDS = 50;
  private static final int DESCRIBED_CHOICES = 100;

  private static final int MENU_SIZE = 200;
  private static final int MAX_FILTERS = 12;
  private static final int MAX_OPTIONS = 20;

  /**
   * Every category with products, its own and those directly under it, and the name above it. One
   * row for each supplier's category.
   */
  private static final String PLACED =
      """
      WITH used AS (
          SELECT category_id, count(*) AS products
          FROM catalog.product
          WHERE supplier_id = ANY(:suppliers) AND status = 'ACTIVE' AND category_id IS NOT NULL
          GROUP BY category_id
      ), placed AS (
          SELECT c.id, c.name, c.parent_id, u.products
          FROM used u JOIN catalog.category c ON c.id = u.category_id
          UNION ALL
          SELECT up.id, up.name, up.parent_id, u.products
          FROM used u
          JOIN catalog.category c ON c.id = u.category_id
          JOIN catalog.category up ON up.supplier_id = c.supplier_id AND up.id = c.parent_id
      ), counted AS (
          SELECT p.id, p.name, sum(p.products) AS products,
                 (SELECT up.name FROM catalog.category up WHERE up.id = p.parent_id) AS parent
          FROM placed p
          GROUP BY p.id, p.name, p.parent_id
      )
      """;

  private final JdbcClient jdbc;
  private final CategoryRepository categories;

  MarketplaceBrowsing(JdbcClient jdbc, CategoryRepository categories) {
    this.jdbc = jdbc;
    this.categories = categories;
  }

  public Page<MarketplaceCategory> categories(MarketplaceScope scope, int page, int size) {
    PageRequest pageable = PageRequest.of(page, size);
    if (scope.suppliers().isEmpty()) {
      return Page.empty(pageable);
    }
    MarketplaceSearch.limitQueries(jdbc);
    record Row(
        String name,
        @Nullable String parent,
        long products,
        long suppliers,
        List<UUID> ids,
        long total) {}
    List<Row> rows =
        jdbc.sql(
                PLACED
                    + """
                    SELECT mode() WITHIN GROUP (ORDER BY name) AS name,
                           mode() WITHIN GROUP (ORDER BY parent) AS parent,
                           sum(products) AS products, count(*) AS suppliers,
                           array_to_string(
                               (array_agg(id ORDER BY products DESC, id))[1\\:%d], ',') AS ids,
                           count(*) OVER () AS total
                    FROM counted
                    GROUP BY lower(name)
                    ORDER BY lower(name)
                    LIMIT :size OFFSET :skip
                    """
                        .formatted(DESCRIBED_CATEGORIES))
            .param("suppliers", MarketplaceSearch.uuids(scope.suppliers()))
            .param("size", size)
            .param("skip", pageable.getOffset())
            .query((rs, i) ->
                new Row(
                    rs.getString("name"),
                    rs.getString("parent"),
                    rs.getLong("products"),
                    rs.getLong("suppliers"),
                    Arrays.stream(rs.getString("ids").split(",")).map(UUID::fromString).toList(),
                    rs.getLong("total")))
            .list();
    if (rows.isEmpty()) {
      long total =
          page == 0
              ? 0
              : jdbc.sql(PLACED + "SELECT count(DISTINCT lower(name)) FROM counted")
                  .param("suppliers", MarketplaceSearch.uuids(scope.suppliers()))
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
                    r.parent(),
                    r.products(),
                    r.suppliers(),
                    merged(r.ids().stream().map(loaded::get).filter(Objects::nonNull).toList())))
            .toList(),
        pageable,
        rows.getFirst().total());
  }

  public List<MarketplaceMenuItem> menu(MarketplaceScope scope) {
    if (scope.suppliers().isEmpty()) {
      return List.of();
    }
    MarketplaceSearch.limitQueries(jdbc);
    return inTwoLevels(
        jdbc.sql(
                PLACED
                    + """
                    SELECT * FROM (
                        SELECT mode() WITHIN GROUP (ORDER BY name) AS name,
                               mode() WITHIN GROUP (ORDER BY parent) AS parent,
                               sum(products) AS products
                        FROM counted
                        GROUP BY lower(name)
                        ORDER BY products DESC, lower(name)
                        LIMIT :size
                    ) most
                    ORDER BY lower(name)
                    """)
            .param("suppliers", MarketplaceSearch.uuids(scope.suppliers()))
            .param("size", MENU_SIZE)
            .query((rs, i) ->
                new MarketplaceMenuItem(
                    rs.getString("name"), rs.getString("parent"), rs.getLong("products")))
            .list());
  }

  /**
   * Keeps a parent only if it is in the menu and stands at the top. Suppliers can disagree: "Pipes"
   * under "Plumbing" for one, "PVC pipes" under "Pipes" for another.
   */
  static List<MarketplaceMenuItem> inTwoLevels(List<MarketplaceMenuItem> items) {
    Map<String, MarketplaceMenuItem> byName = new HashMap<>();
    items.forEach(i -> byName.put(i.name().toLowerCase(Locale.ROOT), i));
    return items.stream()
        .map(i -> {
          String parent = i.parent();
          MarketplaceMenuItem above =
              parent == null ? null : byName.get(parent.toLowerCase(Locale.ROOT));
          return new MarketplaceMenuItem(
              i.name(),
              above == null || above.parent() != null ? null : above.name(),
              i.products());
        })
        .toList();
  }

  /** A field as suppliers share it: the same key and type, whoever has it. */
  private record Kind(String key, FieldType type) {}

  /** One value of a field, with what is known about the whole field. */
  private record Counted(
      Kind kind,
      String value,
      long products,
      long different,
      long filled,
      @Nullable String min,
      @Nullable String max,
      long total) {}

  public List<MarketplaceFilter> filters(MarketplaceScope scope, String category) {
    if (scope.suppliers().isEmpty() || category.isBlank()) {
      return List.of();
    }
    Map<Kind, List<FieldDefinition>> definitions = new LinkedHashMap<>();
    Map<Kind, List<UUID>> places = new LinkedHashMap<>();
    List<Category> within = categories.within(scope.suppliers(), category.strip());
    for (Category c : within) {
      for (FieldDefinition f : publicFields(c)) {
        if (f.type() != FieldType.LONG_TEXT) {
          Kind kind = new Kind(f.key(), f.type());
          definitions.computeIfAbsent(kind, k -> new ArrayList<>()).add(f);
          places.computeIfAbsent(kind, k -> new ArrayList<>()).add(c.id());
        }
      }
    }
    // 1 to 5 would mean kg for one supplier and g for another.
    places.keySet().removeIf(k -> !sameUnit(Objects.requireNonNull(definitions.get(k))));
    if (places.isEmpty()) {
      return List.of();
    }
    Map<Kind, List<Counted>> values =
        counted(within, places).stream()
            .collect(Collectors.groupingBy(Counted::kind, LinkedHashMap::new, Collectors.toList()));
    return values.values().stream()
        .filter(MarketplaceBrowsing::narrows)
        .sorted(Comparator.comparingLong((List<Counted> v) -> v.getFirst().filled()).reversed())
        .limit(MAX_FILTERS)
        .map(
            v -> filter(Objects.requireNonNull(definitions.get(v.getFirst().kind())).getFirst(), v))
        .toList();
  }

  private static boolean sameUnit(List<FieldDefinition> fields) {
    Set<@Nullable String> units = new HashSet<>();
    fields.forEach(f -> units.add(f.unit()));
    return units.size() == 1;
  }

  /** Every product has the same value: choosing it changes nothing. Names used once don't help. */
  private static boolean narrows(List<Counted> values) {
    Counted most = values.getFirst();
    boolean oneForAll = most.different() == 1 && most.products() == most.total();
    return !oneForAll && (most.kind().type() != FieldType.TEXT || most.products() > 1);
  }

  private static MarketplaceFilter filter(FieldDefinition field, List<Counted> values) {
    Counted any = values.getFirst();
    boolean range =
        field.type() == FieldType.DATE
            || (field.type() == FieldType.NUMBER && any.different() > MAX_OPTIONS);
    Comparator<Counted> order =
        field.type() == FieldType.NUMBER
            ? Comparator.comparing(v -> new BigDecimal(v.value()))
            : Comparator.comparingLong(Counted::products).reversed();
    return new MarketplaceFilter(
        field.key(),
        field.label(),
        field.type().name(),
        field.unit(),
        range
            ? List.of()
            : values.stream()
                .sorted(order)
                .map(v -> new MarketplaceFilter.Option(v.value(), v.products()))
                .toList(),
        range ? any.min() : null,
        range ? any.max() : null);
  }

  /** The most common values of each field, those of most products first. */
  private List<Counted> counted(List<Category> within, Map<Kind, List<UUID>> places) {
    List<UUID> ids = new ArrayList<>();
    List<String> keys = new ArrayList<>();
    List<String> types = new ArrayList<>();
    places.forEach((kind, categoryIds) ->
        categoryIds.forEach(id -> {
          ids.add(id);
          keys.add(kind.key());
          types.add(kind.type().name());
        }));
    MarketplaceSearch.limitQueries(jdbc);
    return jdbc.sql(
            """
            WITH field AS (
                SELECT * FROM unnest(:ids, :keys, :types) WITH ORDINALITY AS f(category_id, key, type, nr)
            ), stored AS MATERIALIZED (
                -- Few different values in many products: counted before anything is worked out.
                SELECT f.key, f.type, min(f.nr) AS nr, p.attributes -> f.key AS value,
                       count(*) AS products
                FROM field f
                JOIN catalog.product p ON p.category_id = f.category_id AND p.status = 'ACTIVE'
                GROUP BY f.key, f.type, p.attributes -> f.key
            ), item AS (
                -- A list gives each of its values, anything else itself. 20 and 20.0 are one number.
                SELECT f.key, f.type, f.nr, f.products,
                       CASE WHEN f.type = 'NUMBER' THEN trim_scale(cast(i #>> '{}' AS numeric)) END AS number,
                       i #>> '{}' AS text
                FROM stored f CROSS JOIN LATERAL jsonb_path_query(f.value, 'lax $[*]') AS i
            ), counted AS (
                SELECT key, type, min(nr) AS nr, coalesce(cast(number AS text), min(text)) AS value,
                       sum(products) AS products,
                       min(number) AS number
                FROM item
                WHERE length(text) <= 100
                GROUP BY key, type, number, lower(text) COLLATE "C"
            ), summed AS (
                SELECT key, type, min(nr) AS nr, value, sum(products) AS products, min(number) AS number
                FROM counted GROUP BY key, type, value
            ), ranked AS (
                SELECT *,
                       row_number() OVER (PARTITION BY key, type ORDER BY products DESC, value) AS place,
                       count(*) OVER f AS different, sum(products) OVER f AS filled,
                       min(nr) OVER f AS first,
                       CASE WHEN type = 'NUMBER' THEN cast(min(number) OVER f AS text)
                            ELSE min(value) OVER f END AS lowest,
                       CASE WHEN type = 'NUMBER' THEN cast(max(number) OVER f AS text)
                            ELSE max(value) OVER f END AS highest
                FROM summed
                WINDOW f AS (PARTITION BY key, type)
            )
            SELECT r.*, (SELECT count(*) FROM catalog.product
                         WHERE category_id = ANY(:within) AND status = 'ACTIVE') AS total
            FROM ranked r
            WHERE place <= :most
            ORDER BY first, place
            """)
        .param("ids", MarketplaceSearch.uuids(ids))
        .param("keys", MarketplaceSearch.array("text", keys))
        .param("types", MarketplaceSearch.array("text", types))
        .param("within", MarketplaceSearch.uuids(within.stream().map(Category::id).toList()))
        .param("most", MAX_OPTIONS)
        .query((rs, i) ->
            new Counted(
                new Kind(rs.getString("key"), FieldType.valueOf(rs.getString("type"))),
                rs.getString("value"),
                rs.getLong("products"),
                rs.getLong("different"),
                rs.getLong("filled"),
                rs.getString("lowest"),
                rs.getString("highest"),
                rs.getLong("total")))
        .list();
  }

  /** The public fields of these categories: one entry per key and type, with everyone's choices. */
  static List<CategoryInfo.Field> merged(Collection<Category> named) {
    Map<Kind, FieldDefinition> first = new LinkedHashMap<>();
    Map<Kind, Set<String>> choices = new LinkedHashMap<>();
    for (Category category : named) {
      for (FieldDefinition field : publicFields(category)) {
        Kind kind = new Kind(field.key(), field.type());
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
                e.getKey().type().name(),
                e.getValue().unit(),
                choices.getOrDefault(e.getKey(), Set.of()).stream()
                    .limit(DESCRIBED_CHOICES)
                    .toList()))
        .toList();
  }

  static List<FieldDefinition> publicFields(Category category) {
    return category.fieldDefinitions().stream()
        .filter(FieldDefinition::marketplaceVisible)
        .toList();
  }
}
