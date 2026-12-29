package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.catalog.MarketplaceCatalog;
import com.agentshelf.catalog.MarketplaceChoice;
import com.agentshelf.catalog.MarketplaceFilter;
import com.agentshelf.catalog.MarketplaceMenuItem;
import com.agentshelf.catalog.MarketplaceProduct;
import com.agentshelf.catalog.MarketplaceScope;
import com.agentshelf.catalog.ProductDetails;
import com.agentshelf.catalog.ProductProfile;
import com.agentshelf.catalog.SearchSuggestions;
import com.agentshelf.marketplace.ListedSupplier;
import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.media.MediaApi;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a buyer's assistant may read: every listed supplier, and of each only what it shows (ADR
 * 0027). Listings are read on every call, so one that is taken down is gone at once. Never calls an
 * LLM.
 */
@Service
public class MarketplaceCatalogService {

  /** Few pages, so catalogs are harder to copy: a search should be narrowed instead. */
  public static final int MAX_PAGE = 9;

  /** The search boxes take no more. */
  private static final int MAX_TYPED = 100;

  private final MarketplaceApi marketplace;
  private final MarketplaceCatalog catalog;
  private final AgentCatalogService answers;
  private final PriceCalculator calculator;
  private final MediaApi media;

  MarketplaceCatalogService(
      MarketplaceApi marketplace,
      MarketplaceCatalog catalog,
      AgentCatalogService answers,
      PriceCalculator calculator,
      MediaApi media) {
    this.marketplace = marketplace;
    this.catalog = catalog;
    this.answers = answers;
    this.calculator = calculator;
    this.media = media;
  }

  /**
   * Active products of listed suppliers, in the published order (ADR 0027).
   *
   * @throws DomainException if an input is out of range (the message is safe to show to the agent)
   */
  @Transactional(readOnly = true)
  public SearchResult search(SearchRequest request) {
    return search(MarketAudience.BUYER, request);
  }

  /** The same for a page of results: variants of a product once (ADR 0040). */
  @Transactional(readOnly = true)
  SearchResult searchCards(SearchRequest request) {
    return search(MarketAudience.BUYER, request, true);
  }

  @Transactional(readOnly = true)
  SearchResult search(MarketAudience audience, SearchRequest request) {
    return search(audience, request, false);
  }

  private SearchResult search(MarketAudience audience, SearchRequest request, boolean grouped) {
    CatalogSearch query = AgentInputs.search(request);
    String currency = currency(request);
    int page = AgentInputs.page(request.page(), MAX_PAGE);
    int size =
        AgentInputs.size(
            request.size(), AgentCatalogService.DEFAULT_SIZE, AgentCatalogService.MAX_SIZE);
    return search(
        audience,
        listed(audience, request.supplierId()),
        query,
        grouped ? MarketplaceChoice.grouped(currency) : MarketplaceChoice.none(currency),
        page,
        size);
  }

  /**
   * Names that continue what someone is typing; none before the second letter.
   *
   * @param supplierId only names of this supplier, as its search finds nothing else
   */
  @Transactional(readOnly = true)
  SearchSuggestions suggest(
      MarketAudience audience, @Nullable String typed, @Nullable String supplierId) {
    String text = typed == null ? "" : AgentInputs.text(typed, "Your search", MAX_TYPED);
    return text.length() < 2
        ? SearchSuggestions.NONE
        : catalog.suggest(scope(audience, listed(audience, supplierId)), text);
  }

  /** The same with a visitor's choices, among these suppliers. */
  SearchResult search(
      MarketAudience audience,
      Map<UUID, ListedSupplier> listed,
      CatalogSearch query,
      MarketplaceChoice choice,
      int page,
      int size) {
    Page<MarketplaceProduct> found =
        catalog.search(scope(audience, listed), query, choice, page, size);
    List<ProductHit> hits = hits(listed, found.getContent());
    return new SearchResult(
        hits, found.getNumber(), found.getSize(), found.getTotalElements(), found.getTotalPages());
  }

  /** These products as a search would show them; what the audience may not see is left out. */
  @Transactional(readOnly = true)
  List<ProductHit> products(MarketAudience audience, Collection<UUID> ids) {
    Map<UUID, ListedSupplier> listed = listed(audience, null);
    return hits(listed, catalog.products(scope(audience, listed), ids));
  }

  List<ProductHit> hits(Map<UUID, ListedSupplier> listed, List<MarketplaceProduct> products) {
    Map<UUID, Map<UUID, Money>> bases = new HashMap<>();
    for (MarketplaceProduct p : products) {
      Money price = p.price();
      if (price != null) {
        bases.computeIfAbsent(p.supplierId(), s -> new HashMap<>()).put(p.id(), price);
      }
    }
    Map<UUID, Map<UUID, Money>> from = calculator.fromPricesOfSeveral(bases);
    Map<UUID, String> thumbnails =
        media.thumbnails(
            products.stream().map(MarketplaceProduct::supplierId).collect(Collectors.toSet()),
            products.stream().map(MarketplaceProduct::id).toList());
    return products.stream()
        .map(p -> {
          Money base = p.price();
          return new ProductHit(
              p.id().toString(),
              p.sku(),
              p.name(),
              p.category(),
              p.unit(),
              base == null ? null : PriceText.of(base),
              base == null
                  ? null
                  : PriceText.of(
                      from.getOrDefault(p.supplierId(), Map.of()).getOrDefault(p.id(), base)),
              base == null,
              p.inStock(),
              p.minOrderQty(),
              p.variants() > 1 ? p.variants() : null,
              thumbnails.get(p.id()),
              AgentInputs.rounded(p.distanceKm()),
              SupplierInfo.of(Objects.requireNonNull(listed.get(p.supplierId()))));
        })
        .toList();
  }

  /** The categories of all listed suppliers by name, with the fields an agent can filter by. */
  @Transactional(readOnly = true)
  public CategoryList categories(@Nullable Integer page, @Nullable Integer size) {
    return categories(MarketAudience.BUYER, page, size);
  }

  @Transactional(readOnly = true)
  CategoryList categories(MarketAudience audience, @Nullable Integer page, @Nullable Integer size) {
    return CategoryList.of(
        catalog
            .categories(
                scope(audience, listed(audience, null)),
                AgentInputs.page(page, AgentCatalogService.MAX_PAGE),
                AgentInputs.size(
                    size, AgentCatalogService.MAX_CATEGORIES, AgentCatalogService.MAX_CATEGORIES))
            .map(c ->
                CategoryList.Entry.of(
                    c.name(), c.parent(), c.products(), c.suppliers(), c.fields())));
  }

  /** The categories as a menu in two levels. */
  @Transactional(readOnly = true)
  List<MarketplaceMenuItem> menu(MarketAudience audience) {
    return catalog.menu(scope(audience, listed(audience, null)));
  }

  /** What a category can be narrowed by, for everyone in it or for one supplier. */
  @Transactional(readOnly = true)
  List<MarketplaceFilter> filters(
      MarketAudience audience, String category, @Nullable String supplierId) {
    return catalog.filters(
        scope(audience, listed(audience, supplierId)),
        AgentInputs.text(category, "category", AgentInputs.MAX_CATEGORY));
  }

  /**
   * One product in full, without what its supplier hides.
   *
   * @throws ProductNotFoundException if no listed supplier has such an active product
   */
  @Transactional(readOnly = true)
  public OfSupplier<ProductDetail> product(String productId) {
    return product(MarketAudience.BUYER, productId);
  }

  @Transactional(readOnly = true)
  OfSupplier<ProductDetail> product(MarketAudience audience, String productId) {
    Found found = found(audience, productId);
    ListedSupplier s = found.supplier();
    return found.answer(
        answers.detail(
            s.supplierId(),
            found.product(),
            s.pricesVisible(),
            s.locationsVisible(),
            new ProductDetail.Seller(
                SupplierInfo.of(s),
                s.website(),
                s.summary(),
                calculator.rules(s.supplierId()).deliveryAreas())));
  }

  /**
   * What a quantity costs, if the supplier shows prices.
   *
   * @throws DomainException if the supplier gives prices by quote only
   */
  @Transactional(readOnly = true)
  public OfSupplier<PriceResult> price(String productId, @Nullable Integer quantity) {
    int asked = AgentInputs.quantity(quantity);
    Found found = found(MarketAudience.BUYER, productId);
    if (!found.supplier().pricesVisible()) {
      throw new DomainException(
          "This supplier gives prices by quote only. Ask for one with request_quote.");
    }
    return found.answer(
        answers.price(found.supplier().supplierId(), found.product().details().id(), asked));
  }

  /** Whether there is enough, or only whether there is any if the supplier hides quantities. */
  @Transactional(readOnly = true)
  public OfSupplier<StockResult> stock(String productId, @Nullable Integer quantity) {
    int asked = AgentInputs.quantity(quantity);
    Found found = found(MarketAudience.BUYER, productId);
    ProductDetails p = found.product().details();
    return found.answer(StockResult.of(p, asked, found.supplier().stockVisible()));
  }

  private record Found(ListedSupplier supplier, ProductProfile product) {
    <T> OfSupplier<T> answer(T body) {
      return new OfSupplier<>(supplier.supplierId(), body);
    }
  }

  private Found found(MarketAudience audience, String productId) {
    UUID id = AgentInputs.productId(productId);
    return catalog
        .supplierOf(id)
        .flatMap(marketplace::listed)
        .flatMap(s -> shownTo(audience, s))
        .flatMap(s -> catalog.product(s.supplierId(), id).map(p -> new Found(s, p)))
        .orElseThrow(ProductNotFoundException::new);
  }

  /** The listed suppliers, or only the one asked for. */
  Map<UUID, ListedSupplier> listed(MarketAudience audience, @Nullable String supplierId) {
    List<ListedSupplier> suppliers;
    if (supplierId == null || supplierId.isBlank()) {
      suppliers = marketplace.listed();
    } else {
      try {
        suppliers = marketplace.listed(UUID.fromString(supplierId.strip())).stream().toList();
      } catch (IllegalArgumentException e) {
        suppliers = List.of();
      }
      if (suppliers.isEmpty()) {
        throw new SupplierNotFoundException();
      }
    }
    Map<UUID, ListedSupplier> byId = new LinkedHashMap<>();
    suppliers.stream()
        .flatMap(s -> shownTo(audience, s).stream())
        .forEach(s -> byId.put(s.supplierId(), s));
    return byId;
  }

  /** The supplier as this audience sees it, or nothing. */
  private static Optional<ListedSupplier> shownTo(MarketAudience audience, ListedSupplier s) {
    return switch (audience) {
      case BUYER -> Optional.of(s);
      case VISITOR -> s.visitorsAllowed() ? Optional.of(s.forVisitors()) : Optional.empty();
      case SHOPPER -> s.visitorsAllowed() ? Optional.of(s.forShoppers()) : Optional.empty();
    };
  }

  static MarketplaceScope scope(MarketAudience audience, Map<UUID, ListedSupplier> listed) {
    Set<UUID> prices = idsWhere(listed, ListedSupplier::pricesVisible);
    return new MarketplaceScope(
        listed.keySet(),
        prices,
        idsWhere(listed, ListedSupplier::locationsVisible),
        switch (audience) {
          case BUYER -> listed.keySet();
          case VISITOR -> Set.of();
          // One choice of the supplier covers both.
          case SHOPPER -> prices;
        });
  }

  private static Set<UUID> idsWhere(
      Map<UUID, ListedSupplier> listed, Predicate<ListedSupplier> shown) {
    return listed.values().stream()
        .filter(shown)
        .map(ListedSupplier::supplierId)
        .collect(Collectors.toSet());
  }

  /** Suppliers price in different currencies, so a price limit means nothing without one. */
  private static @Nullable String currency(SearchRequest request) {
    if (request.maxPrice() == null) {
      return null;
    }
    String currency = request.currency();
    if (currency == null || currency.isBlank()) {
      throw new DomainException(
          "Give the currency of maxPrice, like USD: suppliers price in different currencies.");
    }
    return AgentInputs.currency(currency);
  }
}
