package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.quotes.QuoteItemView;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteView;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.quotes.RequestedItem;
import com.agentshelf.rules.PriceCalculator;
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
      AgentPrincipal agent,
      @Nullable String buyerRef,
      @Nullable List<QuoteItemInput> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    if (items == null || items.isEmpty() || items.size() > PriceCalculator.MAX_ORDER_LINES) {
      throw new DomainException(
          "items must have 1 to " + PriceCalculator.MAX_ORDER_LINES + " products.");
    }
    List<RequestedItem> lines = new ArrayList<>();
    for (QuoteItemInput item : items) {
      lines.add(new RequestedItem(productId(item.productId()), quantity(item.quantity())));
    }
    try {
      return result(
          quotes.requestQuote(
              agent.onlySupplier(),
              agent.agentId(),
              agent.name(),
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
  public QuoteResult status(AgentPrincipal agent, @Nullable String quoteId) {
    UUID id;
    try {
      id = UUID.fromString(quoteId == null ? "" : quoteId.strip());
    } catch (IllegalArgumentException e) {
      throw new QuoteNotFoundException();
    }
    try {
      return result(quotes.quoteOfAgent(agent.onlySupplier(), agent.agentId(), id));
    } catch (NotFoundException e) {
      throw new QuoteNotFoundException();
    }
  }

  private static UUID productId(@Nullable String value) {
    try {
      return UUID.fromString(value == null ? "" : value.strip());
    } catch (IllegalArgumentException e) {
      throw new ProductNotFoundException();
    }
  }

  private static int quantity(@Nullable Integer quantity) {
    if (quantity == null || quantity < 1 || quantity > PriceCalculator.MAX_QUANTITY) {
      throw new DomainException(
          "quantity must be a whole number between 1 and " + PriceCalculator.MAX_QUANTITY + ".");
    }
    return quantity;
  }

  private static QuoteResult result(QuoteView quote) {
    boolean approved = quote.status() == QuoteStatus.APPROVED;
    List<QuoteResult.Line> lines =
        quote.items().stream()
            .filter(i -> !approved || !i.removed())
            .map(i -> line(i, approved))
            .toList();
    Money subtotal =
        approved && quote.finalSubtotal() != null ? quote.finalSubtotal() : quote.subtotal();
    return new QuoteResult(
        quote.id().toString(),
        quote.buyerRef(),
        quote.status().name(),
        meaning(quote),
        PriceText.of(subtotal),
        quote.deliveryArea(),
        quote.expiresAt().toString(),
        quote.createdAt().toString(),
        quote.decidedAt() == null ? null : quote.decidedAt().toString(),
        quote.supplierMessage(),
        lines);
  }

  private static QuoteResult.Line line(QuoteItemView i, boolean approved) {
    Money unit = approved && i.finalUnitPrice() != null ? i.finalUnitPrice() : i.unitPrice();
    Money total = approved && i.finalLineTotal() != null ? i.finalLineTotal() : i.lineTotal();
    int quantity = approved && i.finalQuantity() != null ? i.finalQuantity() : i.quantity();
    return new QuoteResult.Line(
        i.productId().toString(),
        i.sku(),
        i.name(),
        quantity,
        PriceText.of(unit),
        PriceText.of(total),
        approved ? null : i.tierMinQuantity(),
        approved ? false : i.limitedByMaxDiscount(),
        i.stockAtRequest() < quantity);
  }

  private static String meaning(QuoteView quote) {
    return switch (quote.status()) {
      case PENDING ->
          "Waiting for the supplier to approve. The prices are indicative until then. Nothing is"
              + " ordered or reserved.";
      case APPROVED ->
          "The supplier approved this quote. The lines, quantities and prices here are final, and"
              + " valid until expiresAt. Nothing is ordered or reserved yet.";
      case REJECTED -> "The supplier rejected this quote. supplierMessage gives their reason.";
      case EXPIRED -> "This quote ran out before the supplier answered. Ask for a new one.";
    };
  }
}
