package com.agentshelf.quotes;

import com.agentshelf.quotes.internal.application.ConversationService;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

/**
 * Messages between a marketplace buyer and a supplier on one quote (ADR 0038). For people only: no
 * assistant reads or writes them. Someone else's quote looks like it doesn't exist.
 */
@Component
public class QuoteConversations {

  private final ConversationService service;

  QuoteConversations(ConversationService service) {
    this.service = service;
  }

  /**
   * A page of the messages, newest first.
   *
   * @throws NotFoundException if this is not a quote of {@code me}
   */
  public Page<QuoteMessage> messages(QuoteParty me, UUID quoteId, int page, int size) {
    return service.messages(me, quoteId, page, size);
  }

  /**
   * Writes to the other side.
   *
   * @param authorId the buyer, or the supplier's user
   * @throws NotFoundException if this is not a quote of {@code me}
   * @throws DomainException if nobody can write on it now (the message is safe to show)
   */
  public QuoteMessage write(QuoteParty me, UUID authorId, UUID quoteId, @Nullable String text) {
    return service.write(me, authorId, quoteId, text);
  }

  /** {@code me} opened the quote: its messages are read and no email about it is needed. */
  public void markSeen(QuoteParty me, UUID quoteId) {
    service.markSeen(me, quoteId);
  }

  /** How many messages {@code me} hasn't read, for the quotes that have any. */
  public Map<UUID, Integer> unread(QuoteParty me, Collection<UUID> quoteIds) {
    return service.unread(me, quoteIds);
  }

  /** Some buyers or suppliers with news, in random order. Only for the notification job. */
  public List<QuoteParty> toTell(QuoteSide side, int limit) {
    return service.toTell(side, limit);
  }

  /** What {@code me} was not told yet, oldest first. */
  public List<QuoteNewsItem> news(QuoteParty me, int limit) {
    return service.news(me, limit);
  }

  /** Records that {@code me} was told. News that came in the meantime stays. */
  public void told(QuoteParty me, Collection<QuoteNewsItem> items) {
    service.told(me, items);
  }
}
