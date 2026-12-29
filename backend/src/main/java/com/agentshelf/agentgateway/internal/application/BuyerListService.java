package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal.BuyerAssistant;
import com.agentshelf.marketplace.SavedProduct;
import com.agentshelf.marketplace.SavedProducts;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

/**
 * Products a buyer comes back to: saved ones, and those of an earlier quote (ADR 0036). Each is
 * looked up again as a search would show it now, so nothing a supplier hid or took down since then
 * comes back through an old list.
 */
@Service
class BuyerListService {

  private final SavedProducts saved;
  private final MarketplaceCatalogService catalog;
  private final MarketplaceQuoteService quotes;

  BuyerListService(
      SavedProducts saved, MarketplaceCatalogService catalog, MarketplaceQuoteService quotes) {
    this.saved = saved;
    this.catalog = catalog;
    this.quotes = quotes;
  }

  /**
   * @throws ProductNotFoundException if buyers can't find such a product
   */
  void save(BuyerAssistant me, UUID productId) {
    ProductHit product = shown(List.of(productId)).get(productId.toString());
    if (product == null) {
      throw new ProductNotFoundException();
    }
    saved.save(me.buyer().buyerId(), productId, product.name());
  }

  void remove(BuyerAssistant me, UUID productId) {
    saved.remove(me.buyer().buyerId(), productId);
  }

  boolean isSaved(BuyerAssistant me, UUID productId) {
    return saved.has(me.buyer().buyerId(), productId);
  }

  SavedList list(BuyerAssistant me, int page, int size) {
    Page<SavedProduct> found = saved.page(me.buyer().buyerId(), page, size);
    Map<String, ProductHit> products = shown(found.stream().map(SavedProduct::productId).toList());
    return new SavedList(
        found.stream()
            .map(s ->
                new SavedList.Entry(
                    s.productId(), s.name(), s.savedAt(), products.get(s.productId().toString())))
            .toList(),
        found.getNumber(),
        found.getSize(),
        found.getTotalElements(),
        found.getTotalPages());
  }

  /**
   * The lines of one of the buyer's quotes, with the quantities it has now.
   *
   * @throws QuoteNotFoundException if there is no such quote of this buyer
   */
  List<RepeatItem> repeat(BuyerAssistant me, String quoteId) {
    List<QuoteResult.Line> lines = quotes.status(me, quoteId).lines();
    Map<String, ProductHit> products =
        shown(lines.stream().map(l -> UUID.fromString(l.productId())).toList());
    return lines.stream()
        .map(
            l -> new RepeatItem(l.productId(), l.name(), l.quantity(), products.get(l.productId())))
        .toList();
  }

  private Map<String, ProductHit> shown(Collection<UUID> ids) {
    return catalog.products(MarketAudience.BUYER, ids).stream()
        .collect(Collectors.toMap(ProductHit::id, Function.identity()));
  }
}
