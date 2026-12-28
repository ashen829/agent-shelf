package com.agentshelf.quotes;

import com.agentshelf.quotes.internal.application.QuoteService;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.util.Collection;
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
   * Makes a PENDING quote for an agent, or returns the one it already made with this supplier, the
   * same buyerRef and the same request. Prices come from the supplier's rules, never from the
   * caller.
   *
   * @throws DomainException if a rule is broken or the supplier wouldn't accept the order
   * @throws NotFoundException if a product is not one of the supplier's active products
   */
  public QuoteView requestQuote(
      UUID supplierId,
      QuoteRequester requester,
      String buyerRef,
      List<RequestedItem> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    return service.request(supplierId, requester, buyerRef, items, deliveryArea, notes);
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
   * A quote, only if this marketplace buyer asked for it, from whichever supplier.
   *
   * @throws NotFoundException if there is no such quote of this buyer
   */
  public QuoteView quoteOfBuyer(UUID buyerId, UUID quoteId) {
    return service.getForBuyer(buyerId, quoteId);
  }

  /** A page of this marketplace buyer's quotes from every supplier, newest first, without lines. */
  public Page<QuoteView> quotesOfBuyer(UUID buyerId, int page, int size) {
    return service.listOfBuyer(buyerId, page, size);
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

  /**
   * Approves a pending quote with the supplier's lines (a line left out is removed) and restarts
   * its validity from now.
   *
   * @param expectedVersion the version the supplier looked at, to detect a lost update
   * @throws NotFoundException if the supplier has no such quote
   * @throws DomainException if the quote is no longer pending or the lines are not acceptable
   * @throws org.springframework.dao.OptimisticLockingFailureException if the quote changed
   */
  public QuoteView approve(
      UUID supplierId,
      UUID userId,
      UUID quoteId,
      long expectedVersion,
      List<LineDecision> lines,
      @Nullable String message) {
    return service.approve(supplierId, userId, quoteId, expectedVersion, lines, message);
  }

  /** Rejects a pending quote, with a reason the agent will see. Errors as in {@link #approve}. */
  public QuoteView reject(
      UUID supplierId, UUID userId, UUID quoteId, long expectedVersion, String reason) {
    return service.reject(supplierId, userId, quoteId, expectedVersion, reason);
  }

  /** Some suppliers with new quotes, in random order. Only for the notification job. */
  public List<UUID> suppliersWithNewQuotes(int limit) {
    return service.suppliersToNotify(limit);
  }

  /** The supplier's pending quotes nobody told them about yet, oldest first. */
  public List<NewQuote> newQuotes(UUID supplierId, int limit) {
    return service.unnotified(supplierId, limit);
  }

  /** Records that the supplier was told about these quotes, so they are not announced again. */
  public void markNotified(Collection<UUID> quoteIds) {
    service.markNotified(quoteIds);
  }

  /** The supplier's quotes created since a time, counted per agent and state. */
  public List<AgentQuoteStats> statsPerAgent(UUID supplierId, Instant since) {
    return service.statsPerAgent(supplierId, since);
  }
}
