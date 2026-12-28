package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal.BuyerAssistant;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import com.agentshelf.shared.TooManyRequestsException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Service;

/**
 * The marketplace for a buyer who uses the website instead of an assistant (ADR 0032). It is one
 * more caller of the same services, so the same things stay hidden and the same rules and limits
 * apply: website and assistants of one buyer are counted together.
 */
@Service
public class BuyerWebsiteService {

  /** What the supplier reads under "Sent with". */
  static final String NAME = "AgentShelf website";

  private final MarketplaceCatalogService catalog;
  private final MarketplaceQuoteService quotes;
  private final MarketplaceReportService reports;
  private final AgentCallGate gate;
  private final ApplicationEventPublisher events;
  private final boolean open;

  BuyerWebsiteService(
      MarketplaceCatalogService catalog,
      MarketplaceQuoteService quotes,
      MarketplaceReportService reports,
      AgentCallGate gate,
      ApplicationEventPublisher events,
      @Value("${agentshelf.marketplace.enabled:false}") boolean open) {
    this.catalog = catalog;
    this.quotes = quotes;
    this.reports = reports;
    this.gate = gate;
    this.events = events;
    this.open = open;
  }

  public SearchResult search(CurrentBuyer buyer, SearchRequest request) {
    return call(
        buyer,
        me -> {
          try {
            return catalog.search(request);
          } catch (QueryTimeoutException e) {
            throw new DomainException(
                "That search takes too long. Use more words, a category or one supplier.");
          }
        });
  }

  public CategoryList categories(CurrentBuyer buyer) {
    return call(buyer, me -> catalog.categories(0, AgentCatalogService.MAX_CATEGORIES));
  }

  public ProductDetail product(CurrentBuyer buyer, String productId) {
    return call(buyer, me -> looked("get_product", () -> catalog.product(productId)));
  }

  public PriceResult price(CurrentBuyer buyer, String productId, int quantity) {
    return call(buyer, me -> looked("get_price", () -> catalog.price(productId, quantity)));
  }

  public BasketResult requestQuotes(
      CurrentBuyer buyer,
      String reference,
      List<QuoteItemInput> items,
      @Nullable String deliveryArea,
      @Nullable String notes) {
    return call(buyer, me -> quotes.request(me, reference, items, deliveryArea, notes));
  }

  /** The buyer's quotes, newest first, also those their assistants asked for. */
  public QuoteList quotes(CurrentBuyer buyer, int page, int size) {
    return call(buyer, me -> quotes.list(me, page, size));
  }

  public QuoteResult quote(CurrentBuyer buyer, String quoteId) {
    return call(buyer, me -> quotes.status(me, quoteId));
  }

  public void report(
      CurrentBuyer buyer,
      @Nullable String supplierId,
      @Nullable String productId,
      String reason,
      @Nullable String details) {
    call(buyer, me -> reports.report(me, supplierId, productId, reason, details));
  }

  private interface Read<T> {
    OfSupplier<T> read();
  }

  /** The supplier's insights count this like a look by an assistant, without who it was. */
  private <T> T looked(String tool, Read<T> read) {
    long started = System.nanoTime();
    OfSupplier<T> answer = read.read();
    events.publishEvent(
        new AgentToolCalled(
            answer.supplierId(),
            AgentToolCalled.MARKETPLACE,
            "Marketplace buyers",
            tool,
            null,
            null,
            Map.of(),
            false,
            null,
            Outcome.OK,
            (System.nanoTime() - started) / 1_000_000,
            Instant.now()));
    return answer.body();
  }

  private <T> T call(CurrentBuyer buyer, Function<BuyerAssistant, T> work) {
    if (!open) {
      throw new NotFoundException("The marketplace is not open yet.");
    }
    BuyerAssistant me = new BuyerAssistant(buyer.buyerId(), NAME, buyer, Set.of());
    AgentCallGate.Decision decision = gate.admit(me, Instant.now());
    if (!decision.allowed()) {
      throw new TooManyRequestsException(
          "That was a lot at once. Wait a moment, then try again.", decision.retryAfterSeconds());
    }
    try {
      return work.apply(me);
    } catch (AgentNotFoundException e) {
      throw new NotFoundException(String.valueOf(e.getMessage()));
    }
  }
}
