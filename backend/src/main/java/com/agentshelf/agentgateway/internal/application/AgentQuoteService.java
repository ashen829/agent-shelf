package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal.SupplierKey;
import com.agentshelf.quotes.QuoteItemView;
import com.agentshelf.quotes.QuoteRequester;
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
    // Approved, or an offer: the supplier set the lines and prices, so both can be told.
    boolean settled = quote.finalSubtotal() != null;
    boolean priced = settled || !quote.pricesHidden();
    List<QuoteResult.Line> lines =
        quote.items().stream()
            .filter(i -> !settled || !i.removed())
            .map(i -> line(i, settled, priced, quote.pricesHidden(), !quote.stockHidden()))
            .toList();
    List<QuoteResult.LeftOut> leftOut =
        quote.items().stream()
            .filter(QuoteItemView::removed)
            .map(i -> new QuoteResult.LeftOut(i.sku(), i.name(), i.quantity()))
            .toList();
    Money subtotal = quote.finalSubtotal() != null ? quote.finalSubtotal() : quote.subtotal();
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
        leftOut,
        quote.answeredAt() == null ? null : quote.answeredAt().toString(),
        quote.version(),
        seller);
  }

  private static QuoteResult.Line line(
      QuoteItemView i, boolean settled, boolean priced, boolean pricesHidden, boolean stockShown) {
    Money unit = settled && i.finalUnitPrice() != null ? i.finalUnitPrice() : i.unitPrice();
    Money total = settled && i.finalLineTotal() != null ? i.finalLineTotal() : i.lineTotal();
    int quantity = settled && i.finalQuantity() != null ? i.finalQuantity() : i.quantity();
    return new QuoteResult.Line(
        i.productId().toString(),
        i.sku(),
        i.name(),
        quantity,
        priced ? PriceText.of(unit) : null,
        priced ? PriceText.of(total) : null,
        quantity == i.quantity() ? null : i.quantity(),
        pricesHidden || unit.amount().compareTo(i.unitPrice().amount()) == 0
            ? null
            : PriceText.of(i.unitPrice()),
        settled || !priced ? null : i.tierMinQuantity(),
        !settled && priced && i.limitedByMaxDiscount(),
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
      case OFFERED ->
          "The supplier offers these lines, quantities and prices instead, valid until expiresAt."
              + " leftOut lists what they can't supply. Only the buyer can accept or decline the"
              + " offer, on the AgentShelf website. Nothing is ordered or reserved.";
      case DECLINED -> "The buyer declined the supplier's offer.";
      case REJECTED -> "The supplier rejected this quote. supplierMessage gives their reason.";
      case EXPIRED ->
          quote.finalSubtotal() == null
              ? "This quote ran out before the supplier answered. Ask for a new one."
              : "The supplier's offer ran out before the buyer answered. Ask for a new quote.";
    };
  }
}
