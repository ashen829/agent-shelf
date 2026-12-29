package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal.BuyerAssistant;
import com.agentshelf.catalog.MarketplaceCatalog;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.marketplace.ListedSupplier;
import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.quotes.QuoteBuyer;
import com.agentshelf.quotes.QuoteConversations;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteRequester;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteView;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.quotes.RequestedItem;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

/**
 * Quotes for a buyer in the marketplace (ADR 0027). A basket becomes one quote per supplier, each
 * checked by its own supplier's rules and saved on its own, so one can be refused while the others
 * go through. Quotes belong to the buyer, not to the assistant that asked.
 */
@Service
public class MarketplaceQuoteService {

  /** Enough for a real order, too few to write to everyone at once. */
  public static final int MAX_SUPPLIERS = 10;

  private final MarketplaceApi marketplace;
  private final MarketplaceCatalog catalog;
  private final QuotesApi quotes;
  private final QuoteConversations conversations;

  MarketplaceQuoteService(
      MarketplaceApi marketplace,
      MarketplaceCatalog catalog,
      QuotesApi quotes,
      QuoteConversations conversations) {
    this.marketplace = marketplace;
    this.catalog = catalog;
    this.quotes = quotes;
    this.conversations = conversations;
  }

  /** One supplier's part of the basket. */
  private record Part(ListedSupplier supplier, List<RequestedItem> items) {}

  /**
   * Asks every supplier in the basket for a quote. Sending the same buyerRef and items again
   * returns the same quotes.
   *
   * @throws DomainException if the basket itself is wrong (the message is safe to show)
   */
  public BasketResult request(
      BuyerAssistant agent,
      @Nullable String buyerRef,
      @Nullable List<QuoteItemInput> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    Map<UUID, Part> parts = new LinkedHashMap<>();
    List<String> unknown = new ArrayList<>();
    for (QuoteItemInput item : AgentInputs.items(items)) {
      int quantity = AgentInputs.quantity(item.quantity());
      Optional<ListedSupplier> supplier = supplierOf(item.productId());
      if (supplier.isEmpty()) {
        unknown.add(shown(item.productId()));
        continue;
      }
      parts
          .computeIfAbsent(
              supplier.get().supplierId(), id -> new Part(supplier.get(), new ArrayList<>()))
          .items()
          .add(new RequestedItem(AgentInputs.productId(item.productId()), quantity));
    }
    if (parts.size() > MAX_SUPPLIERS) {
      throw new DomainException(
          "One request can go to at most " + MAX_SUPPLIERS + " suppliers. Split it.");
    }

    List<QuoteResult> made = new ArrayList<>();
    List<BasketResult.Refused> refused = new ArrayList<>();
    for (Part part : parts.values()) {
      ListedSupplier supplier = part.supplier();
      try {
        QuoteView quote =
            quotes.requestQuote(
                supplier.supplierId(),
                requester(agent, supplier),
                buyerRef == null ? "" : buyerRef,
                part.items(),
                deliveryArea,
                notes);
        made.add(AgentQuoteService.result(quote, seller(quote, supplier)));
      } catch (DomainException e) {
        refused.add(refused(part, e.getMessage()));
      } catch (NotFoundException e) {
        // Archived in the moment between the two reads.
        refused.add(refused(part, null));
      }
    }
    if (!unknown.isEmpty()) {
      refused.add(new BasketResult.Refused(null, unknown, "Product not found."));
    }
    return new BasketResult(made, refused);
  }

  /**
   * The state of a quote this buyer asked for, through any of their assistants.
   *
   * @throws QuoteNotFoundException if there is no such quote of this buyer
   */
  public QuoteResult status(BuyerAssistant agent, @Nullable String quoteId) {
    UUID id = AgentInputs.quoteId(quoteId);
    try {
      return withSeller(quotes.quoteOfBuyer(agent.buyer().buyerId(), id));
    } catch (NotFoundException e) {
      throw new QuoteNotFoundException();
    }
  }

  /** The buyer accepts an offer. On the website only: no MCP tool leads here (ADR 0038). */
  QuoteResult acceptOffer(CurrentBuyer buyer, UUID quoteId, long version) {
    return withSeller(quotes.acceptOffer(buyer.buyerId(), quoteId, version));
  }

  /** The buyer declines an offer. On the website only. */
  QuoteResult declineOffer(
      CurrentBuyer buyer, UUID quoteId, long version, @Nullable String reason) {
    return withSeller(quotes.declineOffer(buyer.buyerId(), quoteId, version, reason));
  }

  private QuoteResult withSeller(QuoteView quote) {
    return AgentQuoteService.result(
        quote, marketplace.onceListed(quote.supplierId()).map(s -> seller(quote, s)).orElse(null));
  }

  /** This buyer's quotes, newest first, through whatever they were asked. */
  public QuoteList list(BuyerAssistant agent, int page, int size) {
    Page<QuoteView> found = quotes.quotesOfBuyer(agent.buyer().buyerId(), page, size);
    Map<UUID, Integer> unread =
        conversations.unread(
            QuoteParty.buyer(agent.buyer().buyerId()), found.stream().map(QuoteView::id).toList());
    Map<UUID, Optional<ListedSupplier>> suppliers = new HashMap<>();
    List<QuoteList.Entry> entries =
        found.stream()
            .map(q -> {
              Optional<ListedSupplier> supplier =
                  suppliers.computeIfAbsent(q.supplierId(), marketplace::onceListed);
              return new QuoteList.Entry(
                  AgentQuoteService.result(q, supplier.map(s -> seller(q, s)).orElse(null)),
                  q.itemCount(),
                  supplier.map(ListedSupplier::name).orElse(null),
                  unread.getOrDefault(q.id(), 0));
            })
            .toList();
    return new QuoteList(
        entries,
        found.getNumber(),
        found.getSize(),
        found.getTotalElements(),
        found.getTotalPages());
  }

  private Optional<ListedSupplier> supplierOf(@Nullable String productId) {
    try {
      return catalog.supplierOf(AgentInputs.productId(productId)).flatMap(marketplace::listed);
    } catch (ProductNotFoundException e) {
      return Optional.empty();
    }
  }

  private static QuoteRequester requester(BuyerAssistant agent, ListedSupplier supplier) {
    CurrentBuyer buyer = agent.buyer();
    return new QuoteRequester(
        buyer.buyerId(),
        agent.name(),
        new QuoteBuyer(buyer.companyName(), buyer.contactName(), buyer.country(), buyer.email()),
        !supplier.pricesVisible(),
        !supplier.stockVisible());
  }

  private static QuoteResult.Seller seller(QuoteView quote, ListedSupplier supplier) {
    return new QuoteResult.Seller(
        SupplierInfo.of(supplier),
        quote.status() == QuoteStatus.APPROVED ? supplier.contactEmail() : null);
  }

  private static BasketResult.Refused refused(Part part, @Nullable String reason) {
    return new BasketResult.Refused(
        SupplierInfo.of(part.supplier()),
        part.items().stream().map(i -> i.productId().toString()).toList(),
        reason == null ? "Product not found." : reason);
  }

  /** The agent's own text comes back, but never more than an ID's length of it. */
  private static String shown(@Nullable String productId) {
    String text = productId == null ? "" : productId.strip();
    return text.length() <= 36 ? text : text.substring(0, 36);
  }
}
