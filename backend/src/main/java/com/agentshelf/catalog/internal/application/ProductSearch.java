package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.persistence.CatalogSqlFunctions;
import com.agentshelf.catalog.internal.persistence.CategoryCount;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ProductDistance;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import com.agentshelf.shared.DomainException;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds one supplier's products. Used by the dashboard today and by the AI agent gateway (M4)
 * through {@code CatalogApi}. Every query is scoped to the given supplier.
 */
@Service
public class ProductSearch {

  public static final int MAX_TEXT_LENGTH = 100;
  public static final int MAX_WORDS = 8;

  /** Words people write in a sentence, which product names rarely hold. */
  static final Set<String> FILLERS =
      Set.of(
          "a", "an", "and", "at", "by", "for", "from", "in", "near", "of", "on", "or", "the", "to",
          "with");

  private final ProductRepository products;
  private final CategoryRepository categories;

  ProductSearch(ProductRepository products, CategoryRepository categories) {
    this.products = products;
    this.categories = categories;
  }

  /**
   * Products of the supplier, in a category also those of its subcategories. Untrusted filters on
   * custom field values need a category, because field keys belong to its template, and are checked
   * against it (ADR 0023) and against those of its subcategories.
   */
  @Transactional(readOnly = true)
  public Page<Product> search(
      UUID supplierId,
      ProductQuery query,
      Map<String, ? extends @Nullable Object> attributeFilters,
      int page,
      int size) {
    String categoryName = query.category();
    if (categoryName == null || categoryName.isBlank()) {
      if (!attributeFilters.isEmpty()) {
        throw new DomainException("Choose a category to filter by its fields.", "category");
      }
      return find(supplierId, query, page, size);
    }
    String name = categoryName.strip();
    List<Category> places = new ArrayList<>(categories.within(List.of(supplierId), name));
    // The category itself first: when nothing accepts the filters, its fields are the ones to name.
    places.sort(Comparator.comparing((Category c) -> !c.name().equalsIgnoreCase(name)));
    if (attributeFilters.isEmpty()) {
      List<String> names =
          places.isEmpty() ? List.of(name) : places.stream().map(Category::name).toList();
      return find(
          supplierId,
          query.within(List.of(new ProductQuery.InCategories(names, List.of()))),
          page,
          size);
    }
    if (places.isEmpty()) {
      throw new DomainException("There is no category with this name.", "category");
    }
    List<ProductQuery.InCategories> accepting = new ArrayList<>();
    DomainException refused = null;
    for (Category place : places) {
      try {
        accepting.add(
            new ProductQuery.InCategories(
                List.of(place.name()),
                AttributeFilters.parse(place.name(), attributeFilters, place.fieldDefinitions())));
      } catch (DomainException e) {
        refused = refused == null ? e : refused;
      }
    }
    if (accepting.isEmpty() && refused != null) {
      throw refused;
    }
    return find(supplierId, query.within(accepting), page, size);
  }

  @Transactional(readOnly = true)
  public Page<Product> search(UUID supplierId, ProductQuery query, int page, int size) {
    return search(supplierId, query, Map.of(), page, size);
  }

  private Page<Product> find(UUID supplierId, ProductQuery query, int page, int size) {
    // Nearest first is set by the specification, because Sort can't order by an expression.
    Sort order = query.nearestFirst() ? Sort.unsorted() : query.sort().sort();
    return products.findAll(specification(supplierId, query), PageRequest.of(page, size, order));
  }

  /**
   * A category's name as stored, found ignoring case; the given name when there is no such category
   * (it then matches nothing), and null for none.
   */
  @Transactional(readOnly = true)
  public @Nullable String categoryName(UUID supplierId, @Nullable String name) {
    if (name == null || name.isBlank()) {
      return null;
    }
    return categories.findByName(supplierId, name.strip()).map(Category::name).orElse(name.strip());
  }

  /**
   * How far these products of the supplier are from a place, in km. Those without one are missing.
   */
  @Transactional(readOnly = true)
  public Map<UUID, Double> distancesKm(
      UUID supplierId, Collection<UUID> ids, CatalogSearch.Near near) {
    Map<UUID, Double> km = new HashMap<>();
    for (ProductDistance d :
        products.distances(supplierId, ids, near.latitude(), near.longitude())) {
      km.put(d.getId(), d.getMetres() / 1000);
    }
    return km;
  }

  @Transactional(readOnly = true)
  public Page<CategoryCount> categories(UUID supplierId, int page, int size) {
    return products
        .categoriesWithParents(supplierId, PageRequest.of(page, size))
        .map(c -> new CategoryCount(c.getName(), c.getCount()));
  }

  /**
   * Lower-cased words, each escaped for LIKE so % _ and \ only match themselves. Every word has to
   * match, so small filler words are left out, unless there is nothing else.
   */
  static List<String> words(String text) {
    String trimmed = text.strip();
    if (trimmed.length() > MAX_TEXT_LENGTH) {
      throw new DomainException("Search text can be at most 100 characters.");
    }
    List<String> words =
        Arrays.stream(trimmed.toLowerCase(Locale.ROOT).split("\\s+"))
            .filter(w -> !w.isEmpty())
            .distinct()
            .toList();
    List<String> telling = words.stream().filter(w -> !FILLERS.contains(w)).toList();
    if (!telling.isEmpty()) {
      words = telling;
    }
    if (words.size() > MAX_WORDS) {
      throw new DomainException("Search with at most 8 words.");
    }
    return words.stream().map(w -> "%" + escaped(w) + "%").toList();
  }

  /** Text for a LIKE pattern in which % _ and \ only match themselves. */
  static String escaped(String text) {
    return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }

  private static Predicate attributeFilter(
      CriteriaBuilder cb, Expression<String> attributes, AttributeFilter filter) {
    return switch (filter) {
      case AttributeFilter.ContainsAny any ->
          cb.or(
              any.json().stream()
                  .map(json ->
                      cb.isTrue(
                          cb.function(
                              CatalogSqlFunctions.CONTAIN,
                              Boolean.class,
                              attributes,
                              cb.literal(json))))
                  .toArray(Predicate[]::new));
      case AttributeFilter.TextIn text ->
          cb.lower(
                  cb.function(
                      CatalogSqlFunctions.TEXT, String.class, attributes, cb.literal(text.key())))
              .in(text.values());
      case AttributeFilter.Range range ->
          cb.isTrue(
              cb.function(
                  CatalogSqlFunctions.MATCH,
                  Boolean.class,
                  attributes,
                  cb.literal(range.path()),
                  cb.literal(range.variables())));
    };
  }

  private static Specification<Product> specification(UUID supplierId, ProductQuery query) {
    return (root, criteria, cb) -> {
      List<Predicate> where = new ArrayList<>();
      where.add(cb.equal(root.get("supplierId"), supplierId));
      where.add(cb.equal(root.get("status"), query.status()));
      String text = query.text();
      if (text != null && !text.isBlank()) {
        for (String pattern : words(text)) {
          where.add(cb.like(root.get("searchText"), pattern, '\\'));
        }
      }
      BigDecimal maxPrice = query.maxPrice();
      if (maxPrice != null) {
        where.add(cb.lessThanOrEqualTo(root.<BigDecimal>get("priceAmount"), maxPrice));
      }
      StockFilter stock = query.stock();
      if (stock == StockFilter.IN_STOCK) {
        where.add(cb.greaterThan(root.<Integer>get("stockQty"), 0));
      } else if (stock == StockFilter.OUT_OF_STOCK) {
        where.add(cb.equal(root.get("stockQty"), 0));
      }
      if (!query.within().isEmpty()) {
        Expression<String> attributes = root.get("attributesJson");
        where.add(
            cb.or(
                query.within().stream()
                    .map(place -> {
                      List<Predicate> all = new ArrayList<>();
                      all.add(root.get("category").in(place.names()));
                      place.filters().forEach(f -> all.add(attributeFilter(cb, attributes, f)));
                      return cb.and(all.toArray(Predicate[]::new));
                    })
                    .toArray(Predicate[]::new)));
      }
      CatalogSearch.Near near = query.near();
      if (near != null) {
        Expression<String> location = root.get("locationPoint");
        Expression<Double> longitude = cb.literal(near.longitude());
        Expression<Double> latitude = cb.literal(near.latitude());
        where.add(
            cb.isTrue(
                cb.function(
                    CatalogSqlFunctions.WITHIN,
                    Boolean.class,
                    location,
                    longitude,
                    latitude,
                    cb.literal(near.radiusKm() * 1000))));
        if (query.nearestFirst()) {
          criteria.orderBy(
              cb.asc(
                  cb.function(
                      CatalogSqlFunctions.DISTANCE, Double.class, location, longitude, latitude)),
              cb.asc(root.get("id")));
        }
      }
      return cb.and(where.toArray(Predicate[]::new));
    };
  }
}
