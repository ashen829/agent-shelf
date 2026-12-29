package com.agentshelf.agentgateway;

import com.agentshelf.agentgateway.MarketProduct.Amount;
import com.agentshelf.agentgateway.internal.application.WebsiteReadService;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The marketplace for another way in that we build ourselves, such as the chat (ADR 0034). It reads
 * through the same services as the MCP tools and the search page, so the same things stay hidden.
 * The caller limits how often it asks.
 */
@Component
public class MarketplaceReader {

  private final WebsiteReadService marketplace;

  MarketplaceReader(WebsiteReadService marketplace) {
    this.marketplace = marketplace;
  }

  /** A first page of products and how many there are in all. */
  public record Found(List<MarketProduct> products, long total) {}

  /** What a quantity costs after the supplier's rules. */
  public record Price(int quantity, Amount unitPrice, Amount total) {}

  /**
   * The best matches in the published order (ADR 0027).
   *
   * @throws DomainException if an input is out of range; the message can be shown
   */
  public Found search(MarketSearch search, int size) {
    return marketplace.search(search, size);
  }

  /** The first categories by name. */
  public List<MarketCategory> categories() {
    return marketplace.categories();
  }

  /**
   * @throws NotFoundException if no listed supplier has such an active product
   */
  public MarketProductDetails product(UUID productId) {
    return marketplace.product(productId);
  }

  /**
   * @throws DomainException if the supplier gives prices by quote only
   * @throws NotFoundException if no listed supplier has such an active product
   */
  public Price price(UUID productId, int quantity) {
    return marketplace.price(productId, quantity);
  }

  /** Those of these products that buyers may see now, in no particular order. */
  public List<MarketProduct> products(Collection<UUID> productIds) {
    return marketplace.products(productIds);
  }
}
