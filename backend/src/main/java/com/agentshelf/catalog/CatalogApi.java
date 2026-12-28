package com.agentshelf.catalog;

import com.agentshelf.catalog.internal.application.CategoryService;
import com.agentshelf.catalog.internal.application.ProductQuery;
import com.agentshelf.catalog.internal.application.ProductSearch;
import com.agentshelf.catalog.internal.application.ProductService;
import com.agentshelf.catalog.internal.application.ProductSort;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductAttributes;
import com.agentshelf.catalog.internal.domain.ProductLocation;
import com.agentshelf.catalog.internal.domain.ProductStatus;
import com.agentshelf.catalog.internal.persistence.CategoryCount;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the catalog module: the only class other modules call. AI cleanup (M2) reads
 * products here and the agent gateway (M4) searches them; the supplier always comes from the
 * caller's own tenant context or tenant-scoped data.
 */
@Component
public class CatalogApi {

  private final ProductSearch search;
  private final ProductRepository products;
  private final ProductService productService;
  private final CategoryService categoryService;
  private final CategoryRepository categories;

  CatalogApi(
      ProductSearch search,
      ProductRepository products,
      ProductService productService,
      CategoryService categoryService,
      CategoryRepository categories) {
    this.search = search;
    this.products = products;
    this.productService = productService;
    this.categoryService = categoryService;
    this.categories = categories;
  }

  /**
   * Active products of one supplier that match {@code query}: by name, or nearest first when it has
   * a place and no words.
   *
   * @throws com.agentshelf.shared.DomainException if a filter doesn't fit the category's fields
   */
  @Transactional(readOnly = true)
  public Page<ProductSummary> searchProducts(
      UUID supplierId, CatalogSearch query, int page, int size) {
    CatalogSearch.Near near = query.near();
    boolean nearestFirst = near != null && (query.text() == null || query.text().isBlank());
    Page<Product> found =
        search.search(
            supplierId,
            new ProductQuery(
                    ProductStatus.ACTIVE,
                    query.text(),
                    search.categoryName(supplierId, query.category()),
                    null,
                    query.maxPrice(),
                    ProductSort.NAME)
                .near(near, nearestFirst),
            query.filters(),
            page,
            size);
    Map<UUID, Double> distances =
        near == null || found.isEmpty()
            ? Map.of()
            : search.distancesKm(supplierId, found.map(Product::id).getContent(), near);
    return found.map(p -> summary(p, distances.get(p.id())));
  }

  /** The supplier's categories by name, with their fields and how many active products each has. */
  @Transactional(readOnly = true)
  public Page<CategoryInfo> categories(UUID supplierId, int page, int size) {
    return categoryService
        .list(supplierId, page, size)
        .map(c ->
            new CategoryInfo(
                c.category().name(),
                c.productCount(),
                c.category().fieldDefinitions().stream()
                    .map(f ->
                        new CategoryInfo.Field(
                            f.key(), f.label(), f.type().name(), f.unit(), f.choices()))
                    .toList()));
  }

  /** Whether the supplier has anything to sell. */
  @Transactional(readOnly = true)
  public boolean hasActiveProducts(UUID supplierId) {
    return products.existsBySupplierIdAndStatus(supplierId, ProductStatus.ACTIVE);
  }

  /** How many of the supplier's custom fields buyers in the marketplace see. */
  @Transactional(readOnly = true)
  public MarketplaceFields marketplaceFields(UUID supplierId) {
    return new MarketplaceFields(
        categories.countFields(supplierId, true), categories.countFields(supplierId, false));
  }

  /** Up to {@code limit} active products of one supplier, by SKU: the input for AI cleanup. */
  @Transactional(readOnly = true)
  public List<ProductSnapshot> activeProducts(UUID supplierId, int limit) {
    return snapshots(
        supplierId,
        products.findBySupplierIdAndStatusOrderBySkuAsc(
            supplierId, ProductStatus.ACTIVE, Limit.of(limit)));
  }

  /**
   * Names of the supplier's categories in use: the first {@code limit} by name, most used first.
   */
  @Transactional(readOnly = true)
  public List<String> categoryNames(UUID supplierId, int limit) {
    return search.categories(supplierId, 0, Math.max(1, limit)).getContent().stream()
        .sorted((a, b) -> Long.compare(b.count(), a.count()))
        .map(CategoryCount::name)
        .toList();
  }

  /** These products of one supplier as they are now. Other suppliers' IDs are simply missing. */
  @Transactional(readOnly = true)
  public List<ProductSnapshot> products(UUID supplierId, Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return snapshots(supplierId, products.findBySupplierIdAndIdIn(supplierId, ids));
  }

  /** The supplier's product with this SKU (ignoring case), whatever its status; empty if none. */
  @Transactional(readOnly = true)
  public Optional<ProductSnapshot> productBySku(UUID supplierId, String sku) {
    return snapshots(
            supplierId, products.findBySkus(supplierId, List.of(sku.toLowerCase(Locale.ROOT))))
        .stream()
        .findFirst();
  }

  /**
   * Applies an approved suggestion: changes one text field, but only if the field still holds
   * {@code expectedCurrent}. A product edited since then, archived, or a value that breaks a
   * product rule is left alone ({@code OUTDATED}).
   */
  public SuggestedChangeResult applySuggestedChange(
      UUID supplierId,
      UUID productId,
      ProductTextField field,
      @Nullable String expectedCurrent,
      String newValue) {
    return productService.applyTextChange(supplierId, productId, field, expectedCurrent, newValue);
  }

  /**
   * Applies an approved suggestion for a custom field: fills it, but only if it is still empty. A
   * product archived or moved to another category since then, or a value that no longer fits the
   * field, is left alone ({@code OUTDATED}).
   */
  public SuggestedChangeResult fillEmptyField(
      UUID supplierId, UUID productId, String fieldKey, String value) {
    return productService.fillEmptyField(supplierId, productId, fieldKey, value);
  }

  /**
   * Pairs of active products of one supplier with nearly the same name, most alike first, at most
   * {@code maxPairs}. Only a hint: the caller decides what counts as a duplicate.
   */
  @Transactional(readOnly = true)
  public List<SimilarProducts> similarNames(UUID supplierId, double minSimilarity, int maxPairs) {
    return products.similarNames(supplierId, minSimilarity, maxPairs).stream()
        .map(p -> new SimilarProducts(p.getFirstId(), p.getSecondId(), p.getSimilarity()))
        .toList();
  }

  /**
   * One of the supplier's products with its price, whatever its status; empty if it isn't theirs.
   */
  @Transactional(readOnly = true)
  public Optional<ProductPrice> productPrice(UUID supplierId, UUID productId) {
    return products
        .findByIdAndSupplierId(productId, supplierId)
        .map(p -> new ProductPrice(p.id(), p.sku(), p.category(), p.unit(), p.price()));
  }

  /** One of the supplier's active products with its price; empty if archived or not theirs. */
  @Transactional(readOnly = true)
  public Optional<ProductPrice> activeProductPrice(UUID supplierId, UUID productId) {
    return products
        .findByIdAndSupplierId(productId, supplierId)
        .filter(Product::isActive)
        .map(p -> new ProductPrice(p.id(), p.sku(), p.category(), p.unit(), p.price()));
  }

  /** One of the supplier's active products in full; empty if archived or not theirs. */
  @Transactional(readOnly = true)
  public Optional<ProductDetails> activeProductDetails(UUID supplierId, UUID productId) {
    return products
        .findByIdAndSupplierId(productId, supplierId)
        .filter(Product::isActive)
        .map(CatalogApi::details);
  }

  /**
   * One of the supplier's active products with its field values and location; empty if archived or
   * not theirs.
   */
  @Transactional(readOnly = true)
  public Optional<ProductProfile> activeProductProfile(UUID supplierId, UUID productId) {
    return products
        .findByIdAndSupplierId(productId, supplierId)
        .filter(Product::isActive)
        .map(p -> new ProductProfile(details(p), fieldValues(supplierId, p), location(p)));
  }

  /**
   * These active products of the supplier in full. Archived, unknown or other suppliers' are
   * missing.
   */
  @Transactional(readOnly = true)
  public List<ProductDetails> activeProductDetails(UUID supplierId, Collection<UUID> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    return products.findBySupplierIdAndIdIn(supplierId, ids).stream()
        .filter(Product::isActive)
        .map(CatalogApi::details)
        .toList();
  }

  /** Up to {@code limit} active products of one supplier with their prices, by SKU. */
  @Transactional(readOnly = true)
  public List<ProductPrice> prices(UUID supplierId, int limit) {
    return products
        .findBySupplierIdAndStatusOrderBySkuAsc(supplierId, ProductStatus.ACTIVE, Limit.of(limit))
        .stream()
        .map(p -> new ProductPrice(p.id(), p.sku(), p.category(), p.unit(), p.price()))
        .toList();
  }

  /** One page of the supplier's active products as the marketplace may show them, by SKU. */
  @Transactional(readOnly = true)
  public Page<PublicProduct> publicProducts(UUID supplierId, int page, int size) {
    Page<Product> found =
        products.findBySupplierIdAndStatus(
            supplierId,
            ProductStatus.ACTIVE,
            PageRequest.of(page, size, Sort.by("sku").and(Sort.by("id"))));
    Map<UUID, List<FieldDefinition>> templates = templates(supplierId, found.getContent());
    return found.map(p -> {
      UUID categoryId = p.categoryId();
      List<FieldDefinition> visible =
          categoryId == null
              ? List.of()
              : templates.getOrDefault(categoryId, List.of()).stream()
                  .filter(FieldDefinition::marketplaceVisible)
                  .toList();
      return new PublicProduct(
          p.id(),
          p.sku(),
          p.name(),
          p.description(),
          p.category(),
          p.unit(),
          fieldValues(visible, p));
    });
  }

  private List<ProductProfile.FieldValue> fieldValues(UUID supplierId, Product p) {
    return p.attributes().toApi().isEmpty()
        ? List.of()
        : fieldValues(categoryService.fields(supplierId, p.categoryId()), p);
  }

  private static List<ProductProfile.FieldValue> fieldValues(
      List<FieldDefinition> template, Product p) {
    Map<String, Object> values = p.attributes().toApi();
    List<ProductProfile.FieldValue> shown = new ArrayList<>();
    for (FieldDefinition f : template) {
      Object value = values.get(f.key());
      if (value != null) {
        shown.add(
            new ProductProfile.FieldValue(f.key(), f.label(), f.type().name(), f.unit(), value));
      }
    }
    return shown;
  }

  private static ProductProfile.@Nullable Location location(Product p) {
    ProductLocation at = p.location();
    return at == null
        ? null
        : new ProductProfile.Location(at.name(), at.latitude(), at.longitude());
  }

  private static ProductDetails details(Product p) {
    return new ProductDetails(
        p.id(),
        p.sku(),
        p.name(),
        p.description(),
        p.category(),
        p.unit(),
        p.price(),
        p.stockQty());
  }

  private Map<UUID, List<FieldDefinition>> templates(UUID supplierId, List<Product> found) {
    Set<UUID> categoryIds =
        found.stream()
            .map(Product::categoryId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    return categoryService.fields(supplierId, categoryIds);
  }

  private List<ProductSnapshot> snapshots(UUID supplierId, List<Product> found) {
    Map<UUID, List<FieldDefinition>> templates = templates(supplierId, found);
    return found.stream()
        .map(p -> {
          UUID categoryId = p.categoryId();
          return snapshot(
              p, categoryId == null ? List.of() : templates.getOrDefault(categoryId, List.of()));
        })
        .toList();
  }

  private static ProductSnapshot snapshot(Product p, List<FieldDefinition> template) {
    ProductAttributes values = p.attributes();
    return new ProductSnapshot(
        p.id(),
        p.version(),
        p.sku(),
        p.name(),
        p.description(),
        p.category(),
        p.unit(),
        template.stream()
            .filter(f -> values.get(f.key()) == null)
            .map(f -> new EmptyField(f.key(), f.label(), f.type().name(), f.unit(), f.choices()))
            .toList());
  }

  private static ProductSummary summary(Product p, @Nullable Double distanceKm) {
    return new ProductSummary(
        p.id(), p.sku(), p.name(), p.category(), p.unit(), p.price(), p.stockQty() > 0, distanceKm);
  }
}
