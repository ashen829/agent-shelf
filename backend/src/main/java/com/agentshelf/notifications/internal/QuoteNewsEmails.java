package com.agentshelf.notifications.internal;

import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.marketplace.ListedSupplier;
import com.agentshelf.marketplace.MarketplaceApi;
import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailException;
import com.agentshelf.notifications.EmailSender;
import com.agentshelf.quotes.QuoteConversations;
import com.agentshelf.quotes.QuoteNewsItem;
import com.agentshelf.quotes.QuoteParty;
import com.agentshelf.quotes.QuoteSide;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells buyers and suppliers about messages and answers on their quotes (ADR 0038): one email with
 * everything new. News is removed only after the email went out, so a failure is retried on the
 * next run. No email repeats what the other side wrote; a supplier's name was checked by staff.
 */
class QuoteNewsEmails {

  /** At most this many buyers, and as many suppliers, get an email per run. */
  static final int PEOPLE = 500;

  /** At most this many lines in one email; the rest follows with the next. */
  static final int LINES = 50;

  /** Older news is not worth retrying: the website shows it anyway. */
  static final Duration GIVE_UP = Duration.ofDays(3);

  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(ZoneOffset.UTC);
  private static final Logger log = LoggerFactory.getLogger(QuoteNewsEmails.class);

  private final QuoteConversations conversations;
  private final IdentityApi identity;
  private final MarketplaceApi marketplace;
  private final EmailSender sender;
  private final String appUrl;

  QuoteNewsEmails(
      QuoteConversations conversations,
      IdentityApi identity,
      MarketplaceApi marketplace,
      EmailSender sender,
      String appUrl) {
    this.conversations = conversations;
    this.identity = identity;
    this.marketplace = marketplace;
    this.sender = sender;
    this.appUrl = appUrl.replaceAll("/+$", "");
  }

  void run() {
    for (QuoteSide side : QuoteSide.values()) {
      conversations.toTell(side, PEOPLE).forEach(this::tell);
    }
  }

  private void tell(QuoteParty party) {
    List<QuoteNewsItem> news = List.of();
    try {
      news = conversations.news(party, LINES);
      List<String> lines = new ArrayList<>();
      for (QuoteNewsItem item : news) {
        String line = line(party.side(), item);
        if (line != null) {
          lines.add(line);
        }
      }
      if (!lines.isEmpty()) {
        for (String to : addresses(party)) {
          sender.send(email(to, lines));
        }
      }
      conversations.told(party, news);
    } catch (EmailException e) {
      log.warn(
          "Could not send quote news to {} {}; it will be retried", party.side(), party.id(), e);
      Instant tooOld = Instant.now().minus(GIVE_UP);
      conversations.told(party, news.stream().filter(n -> n.createdAt().isBefore(tooOld)).toList());
    } catch (RuntimeException e) {
      log.error("Quote news for {} {} failed; it will be retried", party.side(), party.id(), e);
    }
  }

  /** Nobody for a suspended buyer: what they missed is dropped. */
  private List<String> addresses(QuoteParty party) {
    return switch (party.side()) {
      case BUYER -> identity.activeBuyer(party.id()).map(CurrentBuyer::email).stream().toList();
      case SUPPLIER -> identity.contactsOf(party.id()).emails();
    };
  }

  static Email email(String to, List<String> lines) {
    return new Email(
        to,
        "News on your AgentShelf quotes",
        "Hello,\n\n"
            + String.join("\n", lines)
            + "\n\nNothing is ordered or paid on AgentShelf.\n");
  }

  private @Nullable String line(QuoteSide side, QuoteNewsItem item) {
    return switch (side) {
      case SUPPLIER -> supplierLine(item, appUrl + "/quotes?open=" + item.quoteId());
      case BUYER ->
          buyerLine(
              item, supplierName(item.supplierId()), appUrl + "/buyer/quotes/" + item.quoteId());
    };
  }

  static @Nullable String supplierLine(QuoteNewsItem item, String link) {
    String what =
        switch (item.topic()) {
          case MESSAGE -> "A buyer wrote to you about a quote";
          case STATUS ->
              switch (item.status()) {
                case APPROVED -> "A buyer accepted your offer";
                case DECLINED -> "A buyer declined your offer";
                case PENDING, OFFERED, REJECTED, EXPIRED -> null;
              };
        };
    return what == null ? null : "- " + what + ": " + link;
  }

  static @Nullable String buyerLine(QuoteNewsItem item, String supplier, String link) {
    String what =
        switch (item.topic()) {
          case MESSAGE -> supplier + " wrote to you about your quote";
          case STATUS ->
              switch (item.status()) {
                case APPROVED -> supplier + " approved your quote";
                case OFFERED ->
                    supplier
                        + " made you an offer. You can answer it until "
                        + DAY.format(item.expiresAt());
                case REJECTED -> supplier + " can't offer what you asked for";
                case PENDING, DECLINED, EXPIRED -> null;
              };
        };
    return what == null ? null : "- " + what + ": " + link;
  }

  private String supplierName(UUID supplierId) {
    return marketplace
        .onceListed(supplierId)
        .map(ListedSupplier::name)
        .map(name -> name.replaceAll("\\p{Cntrl}", " ").strip())
        .orElse("A supplier");
  }
}
