package com.agentshelf.notifications.internal;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.SupplierContacts;
import com.agentshelf.notifications.Email;
import com.agentshelf.notifications.EmailException;
import com.agentshelf.notifications.EmailSender;
import com.agentshelf.quotes.NewQuote;
import com.agentshelf.quotes.QuotesApi;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells each supplier about the quote requests it has not heard of: one email per user, listing the
 * new quotes. A quote is marked as notified only after the email went out, so a failure is retried
 * on the next run. The text holds only what the supplier set up itself (the agent key's name) and
 * numbers, never anything an agent wrote.
 */
class QuoteDigest {

  /** At most this many quotes are announced per run; the rest follow on the next run. */
  static final int BATCH = 200;

  private static final int LISTED = 20;
  private static final Logger log = LoggerFactory.getLogger(QuoteDigest.class);

  private final QuotesApi quotes;
  private final IdentityApi identity;
  private final EmailSender sender;
  private final String appUrl;

  QuoteDigest(QuotesApi quotes, IdentityApi identity, EmailSender sender, String appUrl) {
    this.quotes = quotes;
    this.identity = identity;
    this.sender = sender;
    this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
  }

  /** One pass: send the digests and mark what was announced. */
  void run() {
    Map<UUID, List<NewQuote>> bySupplier = new LinkedHashMap<>();
    for (NewQuote quote : quotes.newQuotes(BATCH)) {
      bySupplier.computeIfAbsent(quote.supplierId(), id -> new ArrayList<>()).add(quote);
    }
    bySupplier.forEach(this::notifySupplier);
  }

  private void notifySupplier(UUID supplierId, List<NewQuote> news) {
    try {
      SupplierContacts contacts = identity.contactsOf(supplierId);
      for (String to : contacts.emails()) {
        sender.send(email(to, contacts.supplierName(), news));
      }
      quotes.markNotified(news.stream().map(NewQuote::id).toList());
    } catch (EmailException e) {
      log.warn(
          "Could not send the quote digest for supplier {}; it will be retried", supplierId, e);
    } catch (RuntimeException e) {
      log.error("The quote digest for supplier {} failed; it will be retried", supplierId, e);
    }
  }

  Email email(String to, String supplierName, List<NewQuote> news) {
    String subject =
        news.size() == 1
            ? "1 new quote request on AgentShelf"
            : news.size() + " new quote requests on AgentShelf";
    StringBuilder body = new StringBuilder();
    body.append("Hello ").append(clean(supplierName)).append(",\n\n");
    body.append(news.size() == 1 ? "An AI buying agent" : "AI buying agents")
        .append(" asked for ")
        .append(news.size() == 1 ? "a quote" : "quotes")
        .append(". Nothing is accepted until you approve it.\n\n");
    for (NewQuote quote : news.stream().limit(LISTED).toList()) {
      body.append("- ")
          .append(clean(quote.agentName()))
          .append(": ")
          .append(amount(quote.subtotal()))
          .append(", ")
          .append(quote.itemCount())
          .append(quote.itemCount() == 1 ? " line" : " lines")
          .append('\n');
    }
    if (news.size() > LISTED) {
      body.append("... and ").append(news.size() - LISTED).append(" more\n");
    }
    body.append("\nReview them here: ").append(appUrl).append("/quotes\n");
    return new Email(to, subject, body.toString());
  }

  private static String amount(Money money) {
    BigDecimal value = money.amount().stripTrailingZeros();
    if (value.scale() < 2) {
      value = value.setScale(2, RoundingMode.UNNECESSARY);
    }
    return money.currency().value() + " " + value.toPlainString();
  }

  /** Names are the supplier's own, but keep the text on one line anyway. */
  private static String clean(String text) {
    return text.codePoints()
        .map(c -> Character.isISOControl(c) ? ' ' : c)
        .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
        .toString()
        .strip();
  }
}
