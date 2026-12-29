package com.agentshelf.quotes.internal.application;

import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.quotes.QuoteMessage;
import com.agentshelf.quotes.QuoteNewsItem;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteSide;
import com.agentshelf.quotes.QuoteTopic;
import com.agentshelf.quotes.internal.domain.Quote;
import com.agentshelf.quotes.internal.domain.QuoteRules;
import com.agentshelf.quotes.internal.persistence.QuoteMessageStore;
import com.agentshelf.quotes.internal.persistence.QuoteNewsStore;
import com.agentshelf.quotes.internal.persistence.QuoteRepository;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import com.agentshelf.shared.NotFoundException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What buyer and supplier write to each other on a quote, and what they still have to be told. */
@Service
public class ConversationService {

  static final String YOU_ARE_SUSPENDED =
      "Your marketplace listing is suspended, so you can't write to buyers or make offers.";
  static final String SUPPLIER_SUSPENDED = "This supplier can't be reached at the moment.";

  private final QuoteRepository quotes;
  private final QuoteMessageStore messages;
  private final QuoteNewsStore news;
  private final MarketplaceApi marketplace;

  ConversationService(
      QuoteRepository quotes,
      QuoteMessageStore messages,
      QuoteNewsStore news,
      MarketplaceApi marketplace) {
    this.quotes = quotes;
    this.messages = messages;
    this.news = news;
    this.marketplace = marketplace;
  }

  @Transactional(readOnly = true)
  public Page<QuoteMessage> messages(QuoteParty me, UUID quoteId, int page, int size) {
    load(me, quoteId);
    return new PageImpl<>(
        messages.list(me, quoteId, page, size),
        PageRequest.of(page, size),
        messages.count(me, quoteId));
  }

  @Transactional
  public QuoteMessage write(QuoteParty me, UUID authorId, UUID quoteId, @Nullable String text) {
    Quote quote = load(me, quoteId);
    String tidy = QuoteRules.validMessage(text, "text");
    if (tidy == null) {
      throw new DomainException("Write a message first.");
    }
    Instant now = Instant.now();
    if (quote.buyer() == null) {
      throw new DomainException(
          "This quote came with one of your agent keys, so nobody can read a message.");
    }
    if (!QuoteService.view(quote, now, false).messagesOpen()) {
      throw new DomainException("This quote is closed, so nobody can write on it any more.");
    }
    if (marketplace.isSuspended(quote.supplierId())) {
      throw new DomainException(
          me.side() == QuoteSide.SUPPLIER ? YOU_ARE_SUSPENDED : SUPPLIER_SUSPENDED);
    }
    messages.lock(quoteId);
    if (messages.count(me, quoteId) >= QuoteRules.MAX_MESSAGES_PER_QUOTE) {
      throw new DomainException(
          "This quote has " + QuoteRules.MAX_MESSAGES_PER_QUOTE + " messages, which is the most.");
    }
    if (messages.countSinceAnswer(me, quoteId) >= QuoteRules.MAX_MESSAGES_IN_A_ROW) {
      throw new DomainException(
          "You wrote "
              + QuoteRules.MAX_MESSAGES_IN_A_ROW
              + " messages in a row. Wait for an answer before you write again.");
    }
    return add(quote, me.side(), authorId, tidy, now);
  }

  /** Why the buyer declined an offer. Always possible: declining closes the conversation. */
  void addReason(Quote quote, String text, Instant now) {
    add(quote, QuoteSide.BUYER, quote.buyerAgentId(), text, now);
  }

  @Transactional
  public void markSeen(QuoteParty me, UUID quoteId) {
    load(me, quoteId);
    messages.markRead(me, quoteId, Instant.now());
    news.clear(me, quoteId);
  }

  @Transactional(readOnly = true)
  public Map<UUID, Integer> unread(QuoteParty me, Collection<UUID> quoteIds) {
    return messages.unread(me, quoteIds);
  }

  @Transactional(readOnly = true)
  public List<QuoteParty> toTell(QuoteSide side, int limit) {
    return news.toTell(side, limit);
  }

  @Transactional(readOnly = true)
  public List<QuoteNewsItem> news(QuoteParty me, int limit) {
    return news.list(me, limit);
  }

  @Transactional
  public void told(QuoteParty me, Collection<QuoteNewsItem> items) {
    items.forEach(item -> news.told(me, item));
  }

  private QuoteMessage add(Quote quote, QuoteSide author, UUID authorId, String text, Instant now) {
    QuoteMessage message =
        new QuoteMessage(Ids.newId(), author, text, now.truncatedTo(ChronoUnit.MICROS));
    messages.add(quote, message, authorId);
    news.add(quote, author.other(), QuoteTopic.MESSAGE, now);
    return message;
  }

  private Quote load(QuoteParty me, UUID quoteId) {
    Optional<Quote> found =
        switch (me.side()) {
          case SUPPLIER -> quotes.findByIdAndSupplierId(quoteId, me.id());
          case BUYER ->
              quotes.findByIdAndBuyerAgentId(quoteId, me.id()).filter(q -> q.buyer() != null);
        };
    return found.orElseThrow(() -> new NotFoundException(QuoteService.NOT_FOUND));
  }
}
