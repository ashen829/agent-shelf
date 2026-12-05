package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductSummary;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an AI buying agent may read. Every input is checked here, and every read is for the supplier
 * of the agent's key. Never calls an LLM.
 */
@Service
public class AgentCatalogService {

  public static final int MAX_QUERY = 200;
  public static final int MAX_CATEGORY = 100;
  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 50;
  public static final int MAX_PAGE = 1_000;

  private final CatalogApi catalog;
  private final PriceCalculator calculator;

  AgentCatalogService(CatalogApi catalog, PriceCalculator calculator) {
    this.catalog = catalog;
    this.calculator = calculator;
  }

  /**
   * Active products whose SKU, name or category contain every word of {@code query}, optionally in
   * exactly one category, each with its base price and the lowest price its quantity prices reach.
   *
   * @throws DomainException if an input is out of range (the message is safe to show to the agent)
   */
  @Transactional(readOnly = true)
  public SearchResult search(
      AgentPrincipal agent,
      String query,
      @Nullable String category,
      @Nullable Integer page,
      @Nullable Integer size) {
    String text = text(query, "query", MAX_QUERY, true);
    String exactCategory = category == null ? "" : text(category, "category", MAX_CATEGORY, false);
    int pageNumber = page == null ? 0 : page;
    int pageSize = size == null ? DEFAULT_SIZE : size;
    if (pageNumber < 0 || pageNumber > MAX_PAGE) {
      throw new DomainException("page must be between 0 and " + MAX_PAGE + ".");
    }
    if (pageSize < 1 || pageSize > MAX_SIZE) {
      throw new DomainException("size must be between 1 and " + MAX_SIZE + ".");
    }

    UUID supplierId = agent.onlySupplier();
    Page<ProductSummary> found =
        catalog.searchProducts(
            supplierId, text, exactCategory.isEmpty() ? null : exactCategory, pageNumber, pageSize);
    Map<UUID, Money> bases = new LinkedHashMap<>();
    found.forEach(p -> bases.put(p.id(), p.price()));
    Map<UUID, Money> from = calculator.fromPrices(supplierId, bases);
    List<ProductHit> hits =
        found.getContent().stream()
            .map(p ->
                new ProductHit(
                    p.id().toString(),
                    p.sku(),
                    p.name(),
                    p.category(),
                    p.unit(),
                    PriceText.of(p.price()),
                    PriceText.of(from.getOrDefault(p.id(), p.price())),
                    p.inStock()))
            .toList();
    return new SearchResult(
        hits, found.getNumber(), found.getSize(), found.getTotalElements(), found.getTotalPages());
  }

  private static String text(String value, String field, int max, boolean required) {
    String tidy = value.strip();
    if (required && tidy.isEmpty()) {
      throw new DomainException(field + " must not be empty.");
    }
    if (tidy.length() > max) {
      throw new DomainException(field + " must be at most " + max + " characters.");
    }
    if (tidy.codePoints().anyMatch(Character::isISOControl)) {
      throw new DomainException(field + " can't contain control characters.");
    }
    return tidy;
  }
}
