package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal.BuyerAssistant;
import com.agentshelf.catalog.MarketplaceFilter;
import com.agentshelf.catalog.MarketplaceMenuItem;
import com.agentshelf.catalog.SearchSuggestions;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.quotes.QuoteConversations;
import com.agentshelf.quotes.QuoteMessage;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import com.agentshelf.shared.TooManyRequestsException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.domain.Page;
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
  private final QuoteConversations conversations;
  private final MarketplaceReportService reports;
  private final BuyerListService lists;
  private final AgentCallGate gate;
  private final MarketplaceLooks looks;
  private final boolean open;

  BuyerWebsiteService(
      MarketplaceCatalogService catalog,
      MarketplaceQuoteService quotes,
      QuoteConversations conversations,
      MarketplaceReportService reports,
      BuyerListService lists,
      AgentCallGate gate,
      MarketplaceLooks looks,
      @Value("${agentshelf.marketplace.enabled:false}") boolean open) {
    this.catalog = catalog;
    this.quotes = quotes;
    this.conversations = conversations;
    this.reports = reports;
    this.lists = lists;
    this.gate = gate;
    this.looks = looks;
    this.open = open;
  }

  public SearchResult search(CurrentBuyer buyer, SearchRequest request) {
    return call(
        buyer,
        me -> {
          try {
            return catalog.searchCards(request);
          } catch (QueryTimeoutException e) {
            throw new DomainException(
                "That search takes too long. Use more words, a category or one supplier.");
          }
        });
  }

  /** Names that continue what the buyer is typing. */
  public SearchSuggestions suggest(
      CurrentBuyer buyer, @Nullable String typed, @Nullable String supplierId) {
    return call(
        buyer,
        me -> gate.admitSuggestion(buyer.buyerId().toString(), Instant.now()),
        me -> {
          try {
            return catalog.suggest(MarketAudience.BUYER, typed, supplierId);
          } catch (QueryTimeoutException e) {
            // Only a help while typing: the search itself still works.
            return SearchSuggestions.NONE;
          }
        });
  }

  public List<MarketplaceMenuItem> categories(CurrentBuyer buyer) {
    return call(buyer, me -> catalog.menu(MarketAudience.BUYER));
  }

  /** What a category can be narrowed by. */
  public List<MarketplaceFilter> filters(
      CurrentBuyer buyer, String category, @Nullable String supplierId) {
    return call(
        buyer,
        me -> {
          try {
            return catalog.filters(MarketAudience.BUYER, category, supplierId);
          } catch (QueryTimeoutException e) {
            // Only a help: the search itself still works.
            return List.of();
          }
        });
  }

  /** A product, and whether this buyer saved it. */
  public record Opened(ProductDetail product, boolean saved) {}

  public Opened product(CurrentBuyer buyer, UUID productId) {
    return call(
        buyer,
        me ->
            new Opened(
                looks.count("get_product", () -> catalog.product(productId.toString())),
                lists.isSaved(me, productId)));
  }

  public void save(CurrentBuyer buyer, UUID productId) {
    run(buyer, me -> lists.save(me, productId));
  }

  public void removeSaved(CurrentBuyer buyer, UUID productId) {
    run(buyer, me -> lists.remove(me, productId));
  }

  public SavedList saved(CurrentBuyer buyer, int page, int size) {
    return call(buyer, me -> lists.list(me, page, size));
  }

  /** What an earlier quote asked for, to ask again. */
  public List<RepeatItem> repeat(CurrentBuyer buyer, String quoteId) {
    return call(buyer, me -> lists.repeat(me, quoteId));
  }

  public PriceResult price(CurrentBuyer buyer, String productId, int quantity) {
    return call(buyer, me -> looks.count("get_price", () -> catalog.price(productId, quantity)));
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

  /** Takes the supplier's offer as the buyer saw it. */
  public QuoteResult acceptOffer(CurrentBuyer buyer, UUID quoteId, long version) {
    return call(buyer, me -> quotes.acceptOffer(buyer, quoteId, version));
  }

  public QuoteResult declineOffer(
      CurrentBuyer buyer, UUID quoteId, long version, @Nullable String reason) {
    return call(buyer, me -> quotes.declineOffer(buyer, quoteId, version, reason));
  }

  /** What buyer and supplier wrote to each other on a quote, newest first. */
  public Page<QuoteMessage> messages(CurrentBuyer buyer, UUID quoteId, int page, int size) {
    return call(buyer, me -> conversations.messages(party(buyer), quoteId, page, size));
  }

  public QuoteMessage write(CurrentBuyer buyer, UUID quoteId, String text) {
    return call(buyer, me -> conversations.write(party(buyer), buyer.buyerId(), quoteId, text));
  }

  /** The buyer opened the quote, so its messages are read. */
  public void markSeen(CurrentBuyer buyer, UUID quoteId) {
    run(buyer, me -> conversations.markSeen(party(buyer), quoteId));
  }

  private static QuoteParty party(CurrentBuyer buyer) {
    return QuoteParty.buyer(buyer.buyerId());
  }

  public void report(
      CurrentBuyer buyer,
      @Nullable String supplierId,
      @Nullable String productId,
      String reason,
      @Nullable String details) {
    call(buyer, me -> reports.report(me, supplierId, productId, reason, details));
  }

  private void run(CurrentBuyer buyer, Consumer<BuyerAssistant> work) {
    call(
        buyer,
        me -> {
          work.accept(me);
          return true;
        });
  }

  private <T> T call(CurrentBuyer buyer, Function<BuyerAssistant, T> work) {
    return call(buyer, me -> gate.admit(me, Instant.now()), work);
  }

  private <T> T call(
      CurrentBuyer buyer,
      Function<BuyerAssistant, AgentCallGate.Decision> admission,
      Function<BuyerAssistant, T> work) {
    if (!open) {
      throw new NotFoundException("The marketplace is not open yet.");
    }
    BuyerAssistant me = new BuyerAssistant(buyer.buyerId(), NAME, buyer, Set.of());
    AgentCallGate.Decision decision = admission.apply(me);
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
