package com.agentshelf.quotes;

import com.agentshelf.quotes.internal.application.QuoteService;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

/**
 * Public API of the quotes module. The supplier always comes from the caller's own tenant context
 * (the agent's key, or the signed-in user), never from the request.
 */
@Component
public class QuotesApi {

  private final QuoteService service;

  QuotesApi(QuoteService service) {
    this.service = service;
  }

  /**
   * Makes a PENDING quote for an agent, or returns the one it already made with the same buyerRef
   * and the same request. Prices come from the supplier's rules, never from the caller.
   *
   * @throws DomainException if a rule is broken or the supplier wouldn't accept the order
   * @throws NotFoundException if a product is not one of the supplier's active products
   */
  public QuoteView requestQuote(
      UUID supplierId,
      UUID agentId,
      String agentName,
      String buyerRef,
      List<RequestedItem> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    return service.request(supplierId, agentId, agentName, buyerRef, items, deliveryArea, notes);
  }

  /**
   * A quote, only if this agent asked for it.
   *
   * @throws NotFoundException if there is no such quote of this agent
   */
  public QuoteView quoteOfAgent(UUID supplierId, UUID agentId, UUID quoteId) {
    return service.getForAgent(supplierId, agentId, quoteId);
  }

  /**
   * One quote of the supplier, with its lines.
   *
   * @throws NotFoundException if the supplier has no such quote
   */
  public QuoteView quoteOf(UUID supplierId, UUID quoteId) {
    return service.get(supplierId, quoteId);
  }

  /** A page of the supplier's quotes, for the dashboard. */
  public Page<QuoteView> quotesOf(
      UUID supplierId, @Nullable QuoteStatus status, int page, int size) {
    return service.list(supplierId, status, page, size);
  }
}
