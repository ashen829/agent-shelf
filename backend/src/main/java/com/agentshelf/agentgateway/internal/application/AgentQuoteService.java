package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal.SupplierKey;
import com.agentshelf.quotes.QuoteItemView;
import com.agentshelf.quotes.QuoteRequester;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteView;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.quotes.RequestedItem;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * What an AI buying agent may do with quotes: ask for one and look at its own. Every input is
 * checked here, the supplier comes from the agent's key, and a quote always starts PENDING: nothing
 * an agent sends can approve, price or accept anything. Never calls an LLM.
 */
@Service
public class AgentQuoteService {

  private final QuotesApi quotes;

  AgentQuoteService(QuotesApi quotes) {
    this.quotes = quotes;
  }

  /**
   * Asks the supplier for a quote. Sending the same buyerRef and request again returns the same
   * quote.
   *
   * @throws DomainException if an input is out of range, or the supplier wouldn't accept the order
   *     (the message is safe to show to the agent)
   */
  public QuoteResult request(
      SupplierKey agent,
      @Nullable String buyerRef,
      @Nullable List<QuoteItemInput> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    List<RequestedItem> lines = new ArrayList<>();
    for (QuoteItemInput item : AgentInputs.items(items)) {
      lines.add(
          new RequestedItem(
              AgentInputs.productId(item.productId()), AgentInputs.quantity(item.quantity())));
    }
    try {
      return result(
          quotes.requestQuote(
              agent.supplierId(),
              QuoteRequester.key(agent.agentId(), agent.name()),
              buyerRef == null ? "" : buyerRef,
              lines,
              deliveryArea,
              notes));
    } catch (NotFoundException e) {
      throw new ProductNotFoundException();
    }
  }

  /**
   * The state of a quote this agent asked for.
   *
   * @throws QuoteNotFoundException if there is no such quote of this agent
   */
  public QuoteResult status(SupplierKey agent, @Nullable String quoteId) {
    UUID id = AgentInputs.quoteId(quoteId);
    try {
      return result(quotes.quoteOfAgent(agent.supplierId(), agent.agentId(), id));
    } catch (NotFoundException e) {
      throw new QuoteNotFoundException();
    }
  }

  private static QuoteResult result(QuoteView quote) {
    return result(quote, null);
  }

  /** The quote as its asker may see it: without what the supplier hid when they asked. */
  static QuoteResult result(QuoteView quote, QuoteResult.@Nullable Seller seller) {
    boolean approved = quote.status() == QuoteStatus.APPROVED;
    boolean priced = approved || !quote.pricesHidden();
    List<QuoteResult.Line> lines =
        quote.items().stream()
            .filter(i -> !approved || !i.removed())
            .map(i -> line(i, approved, priced, !quote.stockHidden()))
            .toList();
    Money subtotal =
        approved && quote.finalSubtotal() != null ? quote.finalSubtotal() : quote.subtotal();
    return new QuoteResult(
        quote.id().toString(),
        quote.buyerRef(),
        quote.status().name(),
        meaning(quote),
        priced ? PriceText.of(subtotal) : null,
        quote.deliveryArea(),
        quote.expiresAt().toString(),
        quote.createdAt().toString(),
        quote.decidedAt() == null ? null : quote.decidedAt().toString(),
        quote.supplierMessage(),
        lines,
        seller);
  }

  private static QuoteResult.Line line(
      QuoteItemView i, boolean approved, boolean priced, boolean stockShown) {
    Money unit = approved && i.finalUnitPrice() != null ? i.finalUnitPrice() : i.unitPrice();
    Money total = approved && i.finalLineTotal() != null ? i.finalLineTotal() : i.lineTotal();
    int quantity = approved && i.finalQuantity() != null ? i.finalQuantity() : i.quantity();
    return new QuoteResult.Line(
        i.productId().toString(),
        i.sku(),
        i.name(),
        quantity,
        priced ? PriceText.of(unit) : null,
        priced ? PriceText.of(total) : null,
        approved || !priced ? null : i.tierMinQuantity(),
        !approved && priced && i.limitedByMaxDiscount(),
        stockShown ? i.stockAtRequest() < quantity : null);
  }

  private static String meaning(QuoteView quote) {
    return switch (quote.status()) {
      case PENDING ->
          (quote.pricesHidden()
                  ? "Waiting for the supplier, who gives the prices when they approve."
                  : "Waiting for the supplier to approve. The prices are indicative until then.")
              + " Nothing is ordered or reserved.";
      case APPROVED ->
          "The supplier approved this quote. The lines, quantities and prices here are final, and"
              + " valid until expiresAt. Nothing is ordered or reserved yet.";
      case REJECTED -> "The supplier rejected this quote. supplierMessage gives their reason.";
      case EXPIRED -> "This quote ran out before the supplier answered. Ask for a new one.";
    };
  }
}
