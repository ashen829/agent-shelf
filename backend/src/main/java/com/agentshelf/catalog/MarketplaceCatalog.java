package com.agentshelf.catalog;

import com.agentshelf.catalog.internal.application.MarketplaceBrowsing;
import com.agentshelf.catalog.internal.application.MarketplaceSearch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The catalog as buyers in the marketplace see it: several suppliers at once, and never anything a
 * supplier keeps private. The caller says which suppliers are listed; nothing else is read.
 */
@Component
public class MarketplaceCatalog {

  private final MarketplaceSearch search;
  private final MarketplaceBrowsing browsing;

  MarketplaceCatalog(MarketplaceSearch search, MarketplaceBrowsing browsing) {
    this.search = search;
    this.browsing = browsing;
  }

  /**
   * Active products that match, in the published order (ADR 0027). Words are looked for in the SKU,
   * name and category only.
   *
   * @param currency the currency of {@code query.maxPrice()}; needed with it
   * @throws com.agentshelf.shared.DomainException if no supplier's category accepts the filters
   */
  @Transactional(readOnly = true)
  public Page<MarketplaceProduct> search(
      MarketplaceScope scope, CatalogSearch query, @Nullable String currency, int page, int size) {
    return search(scope, query, MarketplaceChoice.none(currency), page, size);
  }

  /** The same with a visitor's choices. An empty query finds everything in the scope. */
  @Transactional(readOnly = true)
  public Page<MarketplaceProduct> search(
      MarketplaceScope scope, CatalogSearch query, MarketplaceChoice choice, int page, int size) {
    return search.search(scope, query, choice, page, size);
  }

  /** Each supplier's newest active products, at most this many of each. */
  @Transactional(readOnly = true)
  public List<MarketplaceProduct> newest(MarketplaceScope scope, int perSupplier) {
    return search.newest(scope, perSupplier);
  }

  /**
   * Names of categories and active products in the scope that continue what someone is typing. They
   * name no supplier, so none can be put first.
   *
   * @throws com.agentshelf.shared.DomainException if the text is too long
   */
  @Transactional(readOnly = true)
  public SearchSuggestions suggest(MarketplaceScope scope, String typed) {
    return search.suggest(scope, typed);
  }

  /** The currencies of the prices that are shown. */
  @Transactional(readOnly = true)
  public List<String> currencies(MarketplaceScope scope) {
    return search.currencies(scope);
  }

  /**
   * These products, as a search would show them, in no particular order. Those that are not active
   * or not of a supplier in the scope are left out.
   */
  @Transactional(readOnly = true)
  public List<MarketplaceProduct> products(MarketplaceScope scope, Collection<UUID> productIds) {
    return search.products(scope, productIds);
  }

  /** The category names listed suppliers have active products in, by name. */
  @Transactional(readOnly = true)
  public Page<MarketplaceCategory> categories(MarketplaceScope scope, int page, int size) {
    return browsing.categories(scope, page, size);
  }

  /** The categories with the most products as a menu in two levels, by name (ADR 0039). */
  @Transactional(readOnly = true)
  public List<MarketplaceMenuItem> menu(MarketplaceScope scope) {
    return browsing.menu(scope);
  }

  /**
   * What a category and its subcategories can be narrowed by: public fields only. None for a name
   * nobody uses.
   */
  @Transactional(readOnly = true)
  public List<MarketplaceFilter> filters(MarketplaceScope scope, String category) {
    return browsing.filters(scope, category);
  }

  /** Whose active product this is. The caller must check that the supplier is listed. */
  @Transactional(readOnly = true)
  public Optional<UUID> supplierOf(UUID productId) {
    return search.supplierOf(productId);
  }

  /**
   * One active product with only its public field values. Its price, stock and location are the
   * real ones: the caller leaves out what the supplier hides.
   */
  @Transactional(readOnly = true)
  public Optional<ProductProfile> product(UUID supplierId, UUID productId) {
    return search.product(supplierId, productId);
  }
}
