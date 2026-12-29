package com.agentshelf.quotes.internal.application;

import com.agentshelf.catalog.CatalogApi;
import com.agentshelf.catalog.ProductDetails;
import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.quotes.AgentQuoteStats;
import com.agentshelf.quotes.LineDecision;
import com.agentshelf.quotes.NewQuote;
import com.agentshelf.quotes.QuoteItemView;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteRequester;
import com.agentshelf.quotes.QuoteSide;
import com.agentshelf.quotes.QuoteStatus;
import com.agentshelf.quotes.QuoteTopic;
import com.agentshelf.quotes.QuoteView;
import com.agentshelf.quotes.RequestedItem;
import com.agentshelf.quotes.internal.domain.Quote;
import com.agentshelf.quotes.internal.domain.QuoteItem;
import com.agentshelf.quotes.internal.domain.QuoteRules;
import com.agentshelf.quotes.internal.persistence.QuoteNewsStore;
import com.agentshelf.quotes.internal.persistence.QuoteRepository;
import com.agentshelf.rules.OrderLine;
import com.agentshelf.rules.OrderLineQuote;
import com.agentshelf.rules.OrderQuote;
import com.agentshelf.rules.PriceCalculator;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Money;
import com.agentshelf.shared.NotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quote requests and reads. Prices only ever come from {@link PriceCalculator}; an order the
 * supplier would not accept (below the minimum, outside their areas) is refused with the reason, so
 * the inbox holds only quotes the supplier could approve. Every quote starts PENDING.
 */
@Service
public class QuoteService {

  private static final String BUYER_REF_UK = "quote_agent_supplier_buyer_ref_uk";
  static final String NOT_FOUND = "Quote not found.";

  /** Emails name no buyer: the name is their own text, and could be made to mislead. */
  static final String MARKETPLACE_BUYER = "A marketplace buyer";

  private final QuoteRepository quotes;
  private final CatalogApi catalog;
  private final PriceCalculator calculator;
  private final MarketplaceApi marketplace;
  private final QuoteNewsStore news;
  private final ConversationService conversations;

  QuoteService(
      QuoteRepository quotes,
      CatalogApi catalog,
      PriceCalculator calculator,
      MarketplaceApi marketplace,
      QuoteNewsStore news,
      ConversationService conversations) {
    this.quotes = quotes;
    this.catalog = catalog;
    this.calculator = calculator;
    this.marketplace = marketplace;
    this.news = news;
    this.conversations = conversations;
  }

  /**
   * Makes a PENDING quote for an agent, or returns the one it already made with the same buyerRef
   * and the same request.
   *
   * @throws DomainException if the request breaks a rule or the supplier wouldn't accept the order
   *     (the message is safe to show to the agent)
   * @throws NotFoundException if a product is not one of the supplier's active products
   */
  @Transactional
  public QuoteView request(
      UUID supplierId,
      QuoteRequester requester,
      String buyerRef,
      List<RequestedItem> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    String ref = QuoteRules.validBuyerRef(buyerRef);
    String area = QuoteRules.validArea(deliveryArea);
    String text = QuoteRules.validNotes(notes);
    if (items.isEmpty() || items.size() > PriceCalculator.MAX_ORDER_LINES) {
      throw new DomainException(
          "items must have 1 to " + PriceCalculator.MAX_ORDER_LINES + " products.");
    }
    String fingerprint = QuoteRules.fingerprint(items, area, text);

    quotes.lockAgent(requester.id());
    Optional<Quote> earlier =
        quotes.findByBuyerAgentIdAndSupplierIdAndBuyerRef(requester.id(), supplierId, ref);
    if (earlier.isPresent()) {
      return sameRequest(earlier.get(), fingerprint);
    }
    Instant now = Instant.now();
    refuseTooMany(supplierId, requester, now);

    OrderQuote priced =
        calculator.quoteOrder(
            supplierId,
            items.stream().map(i -> new OrderLine(i.productId(), i.quantity())).toList(),
            area,
            now);
    refuseIfNotAcceptable(supplierId, priced, area, requester.pricesHidden());

    Map<UUID, ProductDetails> products = new HashMap<>();
    catalog
        .activeProductDetails(supplierId, items.stream().map(RequestedItem::productId).toList())
        .forEach(p -> products.put(p.id(), p));
    Quote quote =
        new Quote(
            supplierId,
            requester,
            ref,
            priced.deliveryArea(),
            text,
            priced.subtotal(),
            !priced.meetsMinimum(),
            fingerprint,
            priced.expiresAt(),
            now);
    int position = 0;
    for (OrderLineQuote line : priced.lines()) {
      ProductDetails product = products.get(line.productId());
      if (product == null) {
        throw new NotFoundException("Product not found.");
      }
      quote.addItem(
          new QuoteItem(
              quote,
              position++,
              line.productId(),
              product.sku(),
              product.name(),
              line.price().quantity(),
              line.price().unitPrice(),
              line.price().total(),
              line.price().tierMinQuantity(),
              line.price().limitedByMaxDiscount(),
              product.stockQty()));
    }
    try {
      quotes.saveAndFlush(quote);
    } catch (DataIntegrityViolationException e) {
      if (!String.valueOf(e.getMostSpecificCause().getMessage()).contains(BUYER_REF_UK)) {
        throw e;
      }
      throw new DomainException(
          "Another request with this buyerRef is being handled right now. Try again.");
    }
    return view(quote, now, true);
  }

  /** One quote of this supplier, with its lines. */
  @Transactional(readOnly = true)
  public QuoteView get(UUID supplierId, UUID quoteId) {
    Quote quote =
        quotes
            .findByIdAndSupplierId(quoteId, supplierId)
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    return view(quote, Instant.now(), true);
  }

  /** One quote, only if this agent asked for it. Anyone else's looks like it doesn't exist. */
  @Transactional(readOnly = true)
  public QuoteView getForAgent(UUID supplierId, UUID agentId, UUID quoteId) {
    Quote quote =
        quotes
            .findByIdAndSupplierIdAndBuyerAgentId(quoteId, supplierId, agentId)
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    return view(quote, Instant.now(), true);
  }

  /** One quote, only if this marketplace buyer asked for it. */
  @Transactional(readOnly = true)
  public QuoteView getForBuyer(UUID buyerId, UUID quoteId) {
    Quote quote =
        quotes
            .findByIdAndBuyerAgentId(quoteId, buyerId)
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    return view(quote, Instant.now(), true);
  }

  /** A marketplace buyer's own quotes, from every supplier. */
  @Transactional(readOnly = true)
  public Page<QuoteView> listOfBuyer(UUID buyerId, int page, int size) {
    Instant now = Instant.now();
    return quotes
        .findByBuyerAgentIdOrderByCreatedAtDescIdDesc(buyerId, PageRequest.of(page, size))
        .map(q -> view(q, now, false));
  }

  /**
   * A page of the supplier's quotes, newest first, optionally only those that read as {@code
   * status}.
   */
  @Transactional(readOnly = true)
  public Page<QuoteView> list(UUID supplierId, @Nullable QuoteStatus status, int page, int size) {
    Instant now = Instant.now();
    PageRequest paging = PageRequest.of(page, size);
    Page<Quote> found;
    if (status == null) {
      found = quotes.findBySupplierIdOrderByCreatedAtDescIdDesc(supplierId, paging);
    } else if (status == QuoteStatus.PENDING || status == QuoteStatus.OFFERED) {
      found = quotes.findOpen(supplierId, status, now, paging);
    } else if (status == QuoteStatus.EXPIRED) {
      found = quotes.findExpired(supplierId, now, paging);
    } else {
      found =
          quotes.findBySupplierIdAndStatusOrderByCreatedAtDescIdDesc(supplierId, status, paging);
    }
    return found.map(q -> view(q, now, false));
  }

  /** The supplier's quotes with messages they haven't read, newest quote first. */
  @Transactional(readOnly = true)
  public Page<QuoteView> listUnread(UUID supplierId, int page, int size) {
    Instant now = Instant.now();
    return quotes
        .findWithUnreadMessages(supplierId, PageRequest.of(page, size))
        .map(q -> view(q, now, false));
  }

  /** Approves a pending quote with the supplier's lines, valid again for the supplier's days. */
  @Transactional
  public QuoteView approve(
      UUID supplierId,
      UUID userId,
      UUID quoteId,
      long expectedVersion,
      List<LineDecision> lines,
      @Nullable String message) {
    Quote quote = loadForDecision(supplierId, quoteId, expectedVersion);
    Instant now = Instant.now();
    quote.approve(lines, message, validUntil(supplierId, now), userId, now);
    return answered(quote, QuoteSide.BUYER, now);
  }

  /** Offers the buyer other terms on an open quote, or replaces the offer made before. */
  @Transactional
  public QuoteView offer(
      UUID supplierId,
      UUID userId,
      UUID quoteId,
      long expectedVersion,
      List<LineDecision> lines,
      @Nullable String message) {
    Quote quote = loadForDecision(supplierId, quoteId, expectedVersion);
    if (marketplace.isSuspended(supplierId)) {
      throw new DomainException(ConversationService.YOU_ARE_SUSPENDED);
    }
    Instant now = Instant.now();
    quote.offer(lines, message, validUntil(supplierId, now), userId, now);
    return answered(quote, QuoteSide.BUYER, now);
  }

  /** The buyer accepts the offer they saw. */
  @Transactional
  public QuoteView acceptOffer(UUID buyerId, UUID quoteId, long expectedVersion) {
    Quote quote = loadOfBuyer(buyerId, quoteId, expectedVersion);
    if (marketplace.isSuspended(quote.supplierId())) {
      throw new DomainException(ConversationService.SUPPLIER_SUSPENDED);
    }
    Instant now = Instant.now();
    quote.acceptOffer(validUntil(quote.supplierId(), now), now);
    return answered(quote, QuoteSide.SUPPLIER, now);
  }

  /** The buyer declines the offer they saw. A reason becomes the last message. */
  @Transactional
  public QuoteView declineOffer(
      UUID buyerId, UUID quoteId, long expectedVersion, @Nullable String reason) {
    Quote quote = loadOfBuyer(buyerId, quoteId, expectedVersion);
    Instant now = Instant.now();
    quote.declineOffer(now);
    String text = QuoteRules.validMessage(reason, "reason");
    if (text != null) {
      conversations.addReason(quote, text, now);
    }
    return answered(quote, QuoteSide.SUPPLIER, now);
  }

  private Instant validUntil(UUID supplierId, Instant now) {
    return now.plus(Duration.ofDays(calculator.rules(supplierId).quoteExpiryDays()));
  }

  /** Saves an answer and notes that the other side should hear of it. */
  private QuoteView answered(Quote quote, QuoteSide toTell, Instant now) {
    quotes.saveAndFlush(quote);
    if (quote.buyer() != null) {
      news.add(quote, toTell, QuoteTopic.STATUS, now);
      // Who just answered has seen the quote.
      news.clear(
          toTell == QuoteSide.BUYER
              ? QuoteParty.supplier(quote.supplierId())
              : QuoteParty.buyer(quote.buyerAgentId()),
          quote.id());
    }
    return view(quote, now, true);
  }

  /** Rejects an open quote, or withdraws the offer on it. */
  @Transactional
  public QuoteView reject(
      UUID supplierId, UUID userId, UUID quoteId, long expectedVersion, String reason) {
    Quote quote = loadForDecision(supplierId, quoteId, expectedVersion);
    Instant now = Instant.now();
    quote.reject(reason, userId, now);
    return answered(quote, QuoteSide.BUYER, now);
  }

  /** Some suppliers with quotes nobody told them about, in random order. For the digest job. */
  @Transactional(readOnly = true)
  public List<UUID> suppliersToNotify(int limit) {
    return quotes.findSuppliersToNotify(Instant.now(), limit);
  }

  /** The supplier's pending quotes nobody told them about, oldest first, at most {@code limit}. */
  @Transactional(readOnly = true)
  public List<NewQuote> unnotified(UUID supplierId, int limit) {
    return quotes.findUnnotified(supplierId, Instant.now(), PageRequest.of(0, limit)).stream()
        .map(q ->
            new NewQuote(
                q.id(),
                q.supplierId(),
                q.buyer() == null ? q.agentName() : MARKETPLACE_BUYER,
                q.subtotal(),
                q.itemCount(),
                q.createdAt()))
        .toList();
  }

  /** Records that the supplier was told about these quotes. */
  @Transactional
  public void markNotified(Collection<UUID> ids) {
    if (!ids.isEmpty()) {
      quotes.markNotified(ids, Instant.now());
    }
  }

  /** Stores EXPIRED on requests and offers that ran out of time; returns how many. */
  @Transactional
  public int expireOverdue() {
    return quotes.expireOverdue(Instant.now());
  }

  /** The supplier's quotes since a time, counted per agent and state. */
  @Transactional(readOnly = true)
  public List<AgentQuoteStats> statsPerAgent(UUID supplierId, Instant since) {
    return quotes.statsPerAgent(supplierId, since, Instant.now()).stream()
        .map(r ->
            new AgentQuoteStats(
                r.getAgentId(),
                r.getAgentName(),
                r.getPending(),
                r.getApproved(),
                r.getRejected(),
                r.getDeclined(),
                r.getExpired()))
        .toList();
  }

  private Quote loadForDecision(UUID supplierId, UUID quoteId, long expectedVersion) {
    Quote quote =
        quotes
            .findByIdAndSupplierId(quoteId, supplierId)
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    requireVersion(quote, expectedVersion);
    return quote;
  }

  private Quote loadOfBuyer(UUID buyerId, UUID quoteId, long expectedVersion) {
    Quote quote =
        quotes
            .findByIdAndBuyerAgentId(quoteId, buyerId)
            .filter(q -> q.buyer() != null)
            .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    requireVersion(quote, expectedVersion);
    return quote;
  }

  private static void requireVersion(Quote quote, long expected) {
    Long version = quote.version();
    if (version == null || version != expected) {
      throw new OptimisticLockingFailureException("Stale quote version");
    }
  }

  private QuoteView sameRequest(Quote earlier, String fingerprint) {
    if (!earlier.requestFingerprint().equals(fingerprint)) {
      throw new DomainException(
          "This buyerRef was already used for a different request. Use a new buyerRef.");
    }
    return view(earlier, Instant.now(), true);
  }

  /** Keeps one buyer or agent from filling an inbox. The lock makes the counts exact. */
  private void refuseTooMany(UUID supplierId, QuoteRequester requester, Instant now) {
    if (quotes.countOpen(requester.id(), now) >= QuoteRules.MAX_PENDING_PER_AGENT) {
      throw new DomainException(
          "There are already "
              + QuoteRules.MAX_PENDING_PER_AGENT
              + " quotes waiting for an answer. Wait for some to be answered.");
    }
    if (requester.buyer() == null) {
      return;
    }
    if (quotes.countOpenWith(requester.id(), supplierId, now)
        >= QuoteRules.MAX_PENDING_PER_BUYER_AND_SUPPLIER) {
      throw new DomainException(
          "There are already "
              + QuoteRules.MAX_PENDING_PER_BUYER_AND_SUPPLIER
              + " quotes waiting for this supplier's answer. Wait for some to be answered.");
    }
    if (quotes.countByBuyerAgentIdAndCreatedAtAfter(requester.id(), now.minus(Duration.ofDays(1)))
        >= QuoteRules.MAX_PER_BUYER_PER_DAY) {
      throw new DomainException(
          "You can ask for at most "
              + QuoteRules.MAX_PER_BUYER_PER_DAY
              + " quotes a day. Try again tomorrow.");
    }
  }

  private void refuseIfNotAcceptable(
      UUID supplierId, OrderQuote priced, @Nullable String area, boolean pricesHidden) {
    List<String> reasons = new java.util.ArrayList<>();
    for (OrderLineQuote line : priced.lines()) {
      if (!line.meetsMinimum()) {
        // The SKU and not the name: assistants read this, and a name can hold any text.
        reasons.add(
            "The minimum order of "
                + line.sku()
                + " is "
                + line.minimumQuantity()
                + " (asked for "
                + line.price().quantity()
                + ").");
      }
    }
    Money minimum = priced.minimumOrder();
    // With hidden prices only the supplier learns it, on the quote: trying quantities until the
    // answer changes would give the price.
    if (!priced.meetsMinimum() && minimum != null && !pricesHidden) {
      reasons.add(
          "The order is below the supplier's minimum order of "
              + text(minimum)
              + " (this order is "
              + text(priced.subtotal())
              + ").");
    }
    if (!priced.deliversThere()) {
      String areas = String.join(", ", calculator.rules(supplierId).deliveryAreas());
      reasons.add(
          area == null
              ? "deliveryArea is required. The supplier delivers to: " + areas + "."
              : "The supplier doesn't deliver to that area. They deliver to: " + areas + ".");
    }
    if (!reasons.isEmpty()) {
      throw new DomainException(String.join(" ", reasons));
    }
  }

  private static String text(Money money) {
    return money.toPlainString() + " " + money.currency().value();
  }

  static QuoteView view(Quote q, Instant now, boolean withItems) {
    List<QuoteItemView> items =
        withItems
            ? q.items().stream()
                .map(i ->
                    new QuoteItemView(
                        i.productId(),
                        i.sku(),
                        i.name(),
                        i.quantity(),
                        i.unitPrice(q.subtotal().currency()),
                        i.lineTotal(q.subtotal().currency()),
                        i.tierMinQuantity(),
                        i.limitedByMaxDiscount(),
                        i.stockAtRequest(),
                        i.removed(),
                        i.finalQuantity(),
                        i.finalUnitPrice(q.subtotal().currency()),
                        i.finalLineTotal(q.subtotal().currency())))
                .toList()
            : List.of();
    QuoteStatus status = q.effectiveStatus(now);
    boolean canOffer =
        q.buyer() != null
            && (status == QuoteStatus.PENDING || status == QuoteStatus.OFFERED)
            && q.offerCount() < QuoteRules.MAX_OFFERS;
    return new QuoteView(
        q.id(),
        q.supplierId(),
        q.version() == null ? 0 : q.version(),
        q.buyerRef(),
        q.agentName(),
        q.buyer(),
        q.pricesHidden(),
        q.stockHidden(),
        q.belowMinimum(),
        status,
        q.deliveryArea(),
        q.notes(),
        q.subtotal(),
        q.itemCount(),
        q.expiresAt(),
        q.createdAt(),
        q.decidedAt(),
        q.supplierMessage(),
        q.finalSubtotal(),
        q.answeredAt(),
        canOffer,
        items);
  }
}
