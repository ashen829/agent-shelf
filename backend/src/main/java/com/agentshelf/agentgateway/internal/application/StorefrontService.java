package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.catalog.CatalogSearch;
import com.agentshelf.catalog.MarketplaceCatalog;
import com.agentshelf.catalog.MarketplaceChoice;
import com.agentshelf.catalog.MarketplaceFilter;
import com.agentshelf.catalog.MarketplaceMenuItem;
import com.agentshelf.catalog.MarketplaceProduct;
import com.agentshelf.catalog.MarketplaceScope;
import com.agentshelf.catalog.ProductVariants;
import com.agentshelf.catalog.SearchSuggestions;
import com.agentshelf.marketplace.ListedSupplier;
import com.agentshelf.media.MediaApi;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NetworkAddress;
import com.agentshelf.shared.NotFoundException;
import com.agentshelf.shared.TooManyRequestsException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The public shop (ADR 0035): what everyone may see without an account, of suppliers who allow it.
 * Reading only, and limited per network address.
 */
@Service
public class StorefrontService {

  public static final int PAGE_SIZE = 24;
  public static final int SUPPLIERS_PER_PAGE = 24;

  /** Search engines read at most this many links from one sitemap file. */
  static final int MAX_LINKS = 50_000;

  private static final int HOME_PRODUCTS = 12;
  private static final int HOME_CATEGORIES = 12;
  private static final int HOME_SUPPLIERS = 6;
  private static final int SIMILAR = 6;

  /** Of each supplier, how many products with a photo can be on the home page or a category. */
  private static final int PHOTOS_PER_SUPPLIER = 60;

  /** A visitor's search, as sent: untrusted and unchecked. */
  public record Query(
      @Nullable String text,
      @Nullable String category,
      @Nullable UUID supplierId,
      @Nullable String city,
      @Nullable String minPrice,
      @Nullable String maxPrice,
      @Nullable String currency,
      boolean inStock,
      Map<String, @Nullable Object> filters,
      MarketplaceChoice.Order order,
      int page) {}

  /**
   * A category and a photo of one of its products.
   *
   * @param parent the category it is under, if any
   */
  public record Category(
      String name, @Nullable String parent, long products, @Nullable String imageUrl) {}

  public record Home(
      List<Category> categories, List<ProductHit> products, List<Seller> suppliers) {}

  /** A supplier with the logo it shows. */
  public record Seller(ListedSupplier supplier, @Nullable String logoUrl) {}

  public record Product(ProductDetail detail, @Nullable String logoUrl) {}

  /** What the filters offer: only what leads to products. */
  public record Options(List<Category> categories, List<String> cities, List<String> currencies) {}

  public record SupplierPage(List<Seller> items, int page, long total) {}

  private final MarketplaceCatalogService marketplace;
  private final MarketplaceCatalog catalog;
  private final MediaApi media;
  private final AgentCallGate gate;
  private final TransactionTemplate reading;
  private final boolean open;
  private final int perMinute;
  private final int perDay;

  StorefrontService(
      MarketplaceCatalogService marketplace,
      MarketplaceCatalog catalog,
      MediaApi media,
      AgentCallGate gate,
      PlatformTransactionManager transactions,
      @Value("${agentshelf.marketplace.enabled:false}") boolean marketplaceOpen,
      @Value("${agentshelf.storefront.enabled:false}") boolean enabled,
      @Value("${agentshelf.storefront.limit-per-minute:240}") int perMinute,
      @Value("${agentshelf.storefront.limit-per-day:10000}") int perDay) {
    if (perMinute < 1 || perDay < perMinute) {
      throw new IllegalArgumentException(
          "agentshelf.storefront limits need 1 <= limit-per-minute <= limit-per-day");
    }
    this.marketplace = marketplace;
    this.catalog = catalog;
    this.media = media;
    this.gate = gate;
    this.reading = new TransactionTemplate(transactions);
    this.reading.setReadOnly(true);
    this.open = marketplaceOpen && enabled;
    this.perMinute = perMinute;
    this.perDay = perDay;
  }

  public Home home(String address) {
    return read(
        address,
        () -> {
          Shop shop = shop();
          Map<UUID, String> photos =
              media.latestThumbnails(shop.suppliers().keySet(), PHOTOS_PER_SUPPLIER);
          List<MarketplaceProduct> pictured = catalog.products(shop.scope(), photos.keySet());
          List<Category> categories = categories(shop, photos, pictured);
          return new Home(
              categories.stream()
                  .filter(c -> c.parent() == null)
                  .sorted(
                      Comparator.comparing((Category c) -> c.imageUrl() == null)
                          .thenComparing(Comparator.comparingLong(Category::products).reversed()))
                  .limit(HOME_CATEGORIES)
                  .toList(),
              marketplace.hits(shop.suppliers(), forHome(shop, pictured)),
              withLogos(
                  inTurn(shop.suppliers().values(), ListedSupplier::supplierId).stream()
                      .limit(HOME_SUPPLIERS)
                      .toList()));
        });
  }

  /**
   * Products with a photo first, then the newest others; suppliers take turns in both, and variants
   * of a product come once.
   */
  private List<MarketplaceProduct> forHome(Shop shop, List<MarketplaceProduct> pictured) {
    Set<UUID> known = new HashSet<>();
    List<MarketplaceProduct> chosen = new ArrayList<>();
    turns(pictured).stream().filter(p -> known.add(p.card())).forEach(chosen::add);
    if (chosen.size() < HOME_PRODUCTS) {
      turns(catalog.newest(shop.scope(), HOME_PRODUCTS)).stream()
          .filter(p -> known.add(p.card()))
          .forEach(chosen::add);
    }
    return chosen.stream().limit(HOME_PRODUCTS).toList();
  }

  /** One product of each supplier, then a second of each, and so on. The mix changes daily. */
  private static List<MarketplaceProduct> turns(List<MarketplaceProduct> products) {
    Map<UUID, Deque<MarketplaceProduct>> bySupplier = new LinkedHashMap<>();
    for (MarketplaceProduct p : inTurn(products, MarketplaceProduct::id)) {
      bySupplier.computeIfAbsent(p.supplierId(), s -> new ArrayDeque<>()).add(p);
    }
    List<MarketplaceProduct> mixed = new ArrayList<>();
    while (mixed.size() < products.size()) {
      for (Deque<MarketplaceProduct> left : bySupplier.values()) {
        MarketplaceProduct next = left.poll();
        if (next != null) {
          mixed.add(next);
        }
      }
    }
    return mixed;
  }

  /** An order that nobody can choose: the same all day, another one tomorrow. */
  private static <T> List<T> inTurn(Collection<T> items, Function<T, UUID> id) {
    String day = LocalDate.now(ZoneOffset.UTC).toString();
    return items.stream()
        .sorted(
            Comparator.comparing((T item) ->
                    UUID.nameUUIDFromBytes((id.apply(item) + day).getBytes(StandardCharsets.UTF_8)))
                .thenComparing(id))
        .toList();
  }

  public Options options(String address) {
    return read(
        address,
        () -> {
          Shop shop = shop();
          Map<UUID, String> photos =
              media.latestThumbnails(shop.suppliers().keySet(), PHOTOS_PER_SUPPLIER);
          return new Options(
              categories(shop, photos, catalog.products(shop.scope(), photos.keySet())),
              shop.suppliers().values().stream()
                  .map(ListedSupplier::city)
                  .filter(Objects::nonNull)
                  .collect(
                      Collectors.toMap(
                          c -> c.toLowerCase(Locale.ROOT), c -> c, (a, b) -> a, TreeMap::new))
                  .values()
                  .stream()
                  .toList(),
              catalog.currencies(shop.scope()));
        });
  }

  private List<Category> categories(
      Shop shop, Map<UUID, String> photos, List<MarketplaceProduct> pictured) {
    Map<String, String> images =
        inTurn(pictured, MarketplaceProduct::id).stream()
            .filter(p -> p.category() != null && photos.containsKey(p.id()))
            .collect(
                Collectors.toMap(
                    p -> Objects.requireNonNull(p.category()).toLowerCase(Locale.ROOT),
                    p -> Objects.requireNonNull(photos.get(p.id())),
                    (first, second) -> first,
                    HashMap::new));
    List<MarketplaceMenuItem> menu = catalog.menu(shop.scope());
    // A category without a photo of its own shows one of its subcategories'.
    for (MarketplaceMenuItem item : menu) {
      String image = images.get(item.name().toLowerCase(Locale.ROOT));
      if (item.parent() != null && image != null) {
        images.putIfAbsent(item.parent().toLowerCase(Locale.ROOT), image);
      }
    }
    return menu.stream()
        .map(c ->
            new Category(
                c.name(), c.parent(), c.products(), images.get(c.name().toLowerCase(Locale.ROOT))))
        .toList();
  }

  /** What a category can be narrowed by: public fields of what the shop shows. */
  public List<MarketplaceFilter> filters(
      String address, String category, @Nullable UUID supplierId) {
    return read(
        address,
        () -> {
          suppliers(supplierId);
          return marketplace.filters(
              MarketAudience.SHOPPER, category, supplierId == null ? null : supplierId.toString());
        });
  }

  /**
   * @throws NotFoundException if there is no such supplier in the shop
   * @throws DomainException if a value is not acceptable; the message can be shown
   */
  public SearchResult search(String address, Query query) {
    CatalogSearch search =
        new CatalogSearch(
            blankToNull(query.text(), "Your search", AgentInputs.MAX_QUERY),
            blankToNull(query.category(), "category", AgentInputs.MAX_CATEGORY),
            price(query.maxPrice(), "The highest price"),
            query.filters(),
            null);
    String currency = query.currency();
    MarketplaceChoice choice =
        new MarketplaceChoice(
            currency == null || currency.isBlank() ? null : AgentInputs.currency(currency),
            price(query.minPrice(), "The lowest price"),
            query.inStock(),
            true,
            query.order());
    String city = blankToNull(query.city(), "city", 100);
    int page = AgentInputs.page(query.page(), MarketplaceCatalogService.MAX_PAGE);
    return read(
        address,
        () -> {
          Map<UUID, ListedSupplier> suppliers = suppliers(query.supplierId());
          if (city != null) {
            suppliers.values().removeIf(s -> !city.equalsIgnoreCase(s.city()));
          }
          return marketplace.search(
              MarketAudience.SHOPPER, suppliers, search, choice, page, PAGE_SIZE);
        });
  }

  /** What a visitor may be typing. Only names of what the shop shows. */
  public SearchSuggestions suggest(String address, @Nullable String typed) {
    return read(
        () -> gate.admitSuggestion(NetworkAddress.hash(address), Instant.now()),
        () -> marketplace.suggest(MarketAudience.SHOPPER, typed, null));
  }

  public Product product(String address, UUID id) {
    return read(
        address,
        () -> {
          OfSupplier<ProductDetail> found =
              marketplace.product(MarketAudience.SHOPPER, id.toString());
          return new Product(
              found.body(), media.logos(List.of(found.supplierId())).get(found.supplierId()));
        });
  }

  /** Other products of the same category, without the product itself and its variants. */
  public List<ProductHit> similar(String address, UUID id) {
    return read(
        address,
        () -> {
          ProductDetail product = marketplace.product(MarketAudience.SHOPPER, id.toString()).body();
          String category = product.category();
          if (category == null) {
            return List.of();
          }
          Set<String> own = new HashSet<>(Set.of(product.id()));
          ProductVariants variants = product.variants();
          if (variants != null) {
            variants.items().forEach(v -> own.add(v.id().toString()));
          }
          return marketplace
              .search(
                  MarketAudience.SHOPPER,
                  suppliers(null),
                  new CatalogSearch(null, category, null, Map.of(), null),
                  MarketplaceChoice.grouped(null),
                  0,
                  SIMILAR + 1)
              .products()
              .stream()
              .filter(p -> !own.contains(p.id()))
              .limit(SIMILAR)
              .toList();
        });
  }

  /** Suppliers by name. */
  public SupplierPage suppliers(String address, int page) {
    return read(
        address,
        () -> {
          Collection<ListedSupplier> all = suppliers(null).values();
          return new SupplierPage(
              withLogos(
                  all.stream()
                      .sorted(
                          Comparator.comparing(ListedSupplier::name, String.CASE_INSENSITIVE_ORDER)
                              .thenComparing(ListedSupplier::supplierId))
                      .skip((long) page * SUPPLIERS_PER_PAGE)
                      .limit(SUPPLIERS_PER_PAGE)
                      .toList()),
              page,
              all.size());
        });
  }

  public Seller supplier(String address, UUID id) {
    return read(address, () -> withLogos(suppliers(id).values()).getFirst());
  }

  private List<Seller> withLogos(Collection<ListedSupplier> suppliers) {
    Map<UUID, String> logos =
        media.logos(suppliers.stream().map(ListedSupplier::supplierId).toList());
    return suppliers.stream().map(s -> new Seller(s, logos.get(s.supplierId()))).toList();
  }

  /** The suppliers and newest products that search engines should know. */
  public Links links(String address) {
    return read(
        address,
        () -> {
          Shop shop = shop();
          int suppliers = Math.min(shop.suppliers().size(), MAX_LINKS / 2);
          int each = suppliers == 0 ? 0 : (MAX_LINKS / 2) / suppliers;
          return new Links(
              shop.suppliers().keySet().stream().limit(suppliers).toList(),
              each == 0
                  ? List.of()
                  : catalog.newest(shop.scope(), each).stream()
                      .map(MarketplaceProduct::id)
                      .limit(MAX_LINKS / 2)
                      .toList());
        });
  }

  public record Links(List<UUID> suppliers, List<UUID> products) {}

  private record Shop(Map<UUID, ListedSupplier> suppliers, MarketplaceScope scope) {}

  private Shop shop() {
    Map<UUID, ListedSupplier> suppliers = suppliers(null);
    return new Shop(suppliers, MarketplaceCatalogService.scope(MarketAudience.SHOPPER, suppliers));
  }

  /** Everyone in the shop, or only this one. */
  private Map<UUID, ListedSupplier> suppliers(@Nullable UUID only) {
    Map<UUID, ListedSupplier> found =
        marketplace.listed(MarketAudience.SHOPPER, only == null ? null : only.toString());
    if (only != null && found.isEmpty()) {
      // Listed, but not for visitors: that must look the same as unknown.
      throw new SupplierNotFoundException();
    }
    return found;
  }

  private <T> T read(String address, Supplier<T> work) {
    return read(
        () -> gate.admitNetwork(NetworkAddress.hash(address), perMinute, perDay, Instant.now()),
        work);
  }

  private <T> T read(Supplier<AgentCallGate.Decision> admission, Supplier<T> work) {
    if (!open) {
      throw new NotFoundException("The shop is not open.");
    }
    AgentCallGate.Decision decision = admission.get();
    if (!decision.allowed()) {
      throw new TooManyRequestsException(
          "That was a lot at once. Wait a moment, then try again.", decision.retryAfterSeconds());
    }
    try {
      return Objects.requireNonNull(reading.execute(status -> work.get()));
    } catch (AgentNotFoundException e) {
      throw new NotFoundException(String.valueOf(e.getMessage()));
    } catch (QueryTimeoutException e) {
      throw new DomainException("That search takes too long. Use more words or a category.");
    }
  }

  private static @Nullable BigDecimal price(@Nullable String value, String name) {
    return value == null || value.isBlank() ? null : AgentInputs.price(value, name);
  }

  private static @Nullable String blankToNull(@Nullable String value, String name, int max) {
    String tidy = value == null ? "" : AgentInputs.text(value, name, max);
    return tidy.isEmpty() ? null : tidy;
  }
}
