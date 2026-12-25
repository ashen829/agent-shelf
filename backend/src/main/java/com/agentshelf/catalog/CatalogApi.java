package com.agentshelf.catalog;

import com.agentshelf.catalog.internal.application.ProductQuery;
import com.agentshelf.catalog.internal.application.ProductSearch;
import com.agentshelf.catalog.internal.application.ProductService;
import com.agentshelf.catalog.internal.application.ProductSort;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductStatus;
import com.agentshelf.catalog.internal.persistence.CategoryCount;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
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

  CatalogApi(ProductSearch search, ProductRepository products, ProductService productService) {
    this.search = search;
    this.products = products;
    this.productService = productService;
  }

  /** Active products of one supplier whose SKU, name or category contain every word. */
  public Page<ProductSummary> searchProducts(UUID supplierId, String text, int page, int size) {
    return searchProducts(supplierId, text, null, page, size);
  }

  /**
   * Active products of one supplier whose SKU, name or category contain every word, and, if given,
   * whose category is exactly {@code category}.
   */
  public Page<ProductSummary> searchProducts(
      UUID supplierId, String text, @Nullable String category, int page, int size) {
    return searchProducts(supplierId, text, category, null, page, size);
  }

  /**
   * As above, and, if given, only products whose price for one unit is at most {@code maxPrice}.
   */
  public Page<ProductSummary> searchProducts(
      UUID supplierId,
      String text,
      @Nullable String category,
      @Nullable BigDecimal maxPrice,
      int page,
      int size) {
    return search
        .search(
            supplierId,
            new ProductQuery(
                ProductStatus.ACTIVE, text, category, null, maxPrice, ProductSort.NAME),
            page,
            size)
        .map(CatalogApi::summary);
  }

  /** Up to {@code limit} active products of one supplier, by SKU: the input for AI cleanup. */
  @Transactional(readOnly = true)
  public List<ProductSnapshot> activeProducts(UUID supplierId, int limit) {
    return products
        .findBySupplierIdAndStatusOrderBySkuAsc(supplierId, ProductStatus.ACTIVE, Limit.of(limit))
        .stream()
        .map(CatalogApi::snapshot)
        .toList();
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
    return products.findBySupplierIdAndIdIn(supplierId, ids).stream()
        .map(CatalogApi::snapshot)
        .toList();
  }

  /** The supplier's product with this SKU (ignoring case), whatever its status; empty if none. */
  @Transactional(readOnly = true)
  public Optional<ProductSnapshot> productBySku(UUID supplierId, String sku) {
    return products.findBySkus(supplierId, List.of(sku.toLowerCase(Locale.ROOT))).stream()
        .findFirst()
        .map(CatalogApi::snapshot);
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

  private static ProductSnapshot snapshot(Product p) {
    return new ProductSnapshot(
        p.id(), p.version(), p.sku(), p.name(), p.description(), p.category(), p.unit());
  }

  private static ProductSummary summary(Product p) {
    return new ProductSummary(
        p.id(), p.sku(), p.name(), p.category(), p.unit(), p.price(), p.stockQty() > 0);
  }
}
