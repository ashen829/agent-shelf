package com.agentshelf.quotes.internal.domain;

import com.agentshelf.quotes.RequestedItem;
import com.agentshelf.shared.DomainException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * What a quote request may contain. The text comes from an AI agent: it is checked here, kept as
 * data, and never followed. Messages are safe to show to the agent (they never repeat its input).
 */
public final class QuoteRules {

  public static final int MAX_BUYER_REF = 64;
  public static final int MAX_NOTES = 1_000;
  public static final int MAX_AREA = 100;
  public static final int MAX_PENDING_PER_AGENT = 100;

  /** Open quotes one marketplace buyer may have with one supplier. */
  public static final int MAX_PENDING_PER_BUYER_AND_SUPPLIER = 10;

  /** Quotes one marketplace buyer may ask for in 24 hours. */
  public static final int MAX_PER_BUYER_PER_DAY = 50;

  public static final int MAX_MESSAGE = 1_000;

  /** Counter-offers a supplier can make on one quote. */
  public static final int MAX_OFFERS = 10;

  /** Messages on one quote, from both sides together. */
  public static final int MAX_MESSAGES_PER_QUOTE = 100;

  /** Messages one side can write before the other answers. */
  public static final int MAX_MESSAGES_IN_A_ROW = 10;

  public static final java.math.BigDecimal MAX_TOTAL =
      new java.math.BigDecimal("9999999999999.9999");

  private QuoteRules() {}

  /** The reference an agent uses to retry safely: stripped, 1 to 64 characters, no controls. */
  public static String validBuyerRef(@Nullable String value) {
    if (value == null || value.isBlank()) {
      throw new DomainException("buyerRef must not be empty.");
    }
    String tidy = value.strip();
    if (tidy.codePointCount(0, tidy.length()) > MAX_BUYER_REF) {
      throw new DomainException("buyerRef must be at most " + MAX_BUYER_REF + " characters.");
    }
    if (tidy.codePoints().anyMatch(Character::isISOControl)) {
      throw new DomainException("buyerRef can't contain control characters.");
    }
    return tidy;
  }

  /** Free text for the supplier: at most 1,000 characters; line breaks and tabs are fine. */
  public static @Nullable String validNotes(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String tidy = value.strip();
    if (tidy.codePointCount(0, tidy.length()) > MAX_NOTES) {
      throw new DomainException("notes must be at most " + MAX_NOTES + " characters.");
    }
    if (tidy.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\t')) {
      throw new DomainException("notes can't contain control characters.");
    }
    return tidy;
  }

  /** The supplier's own text for the agent: a message or a reason. At most 1,000 characters. */
  public static @Nullable String validMessage(@Nullable String value, String name) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String tidy = value.strip();
    if (tidy.codePointCount(0, tidy.length()) > MAX_MESSAGE) {
      throw new DomainException(name + " must be at most " + MAX_MESSAGE + " characters.");
    }
    if (tidy.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\t')) {
      throw new DomainException(name + " can't contain control characters.");
    }
    return tidy;
  }

  /** A quantity the supplier settles for: a whole number from 1 to 10,000,000. */
  public static void requireQuantity(int quantity) {
    if (quantity < 1 || quantity > com.agentshelf.rules.PriceCalculator.MAX_QUANTITY) {
      throw new DomainException(
          "quantity must be a whole number between 1 and "
              + com.agentshelf.rules.PriceCalculator.MAX_QUANTITY
              + ".");
    }
  }

  /** A unit price the supplier settles for: above 0, at most 4 decimal places. */
  public static com.agentshelf.shared.Money supplierPrice(
      java.math.BigDecimal value, com.agentshelf.shared.CurrencyCode currency) {
    if (value.signum() <= 0
        || value.stripTrailingZeros().scale() > com.agentshelf.shared.Money.SCALE
        || value.compareTo(new java.math.BigDecimal("9999999999999.9999")) > 0) {
      throw new DomainException("unitPrice must be above 0, with at most 4 decimal places.");
    }
    return new com.agentshelf.shared.Money(value, currency);
  }

  /** Where to deliver: stripped, at most 100 characters, no controls; blank means none given. */
  public static @Nullable String validArea(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String tidy = value.strip();
    if (tidy.codePointCount(0, tidy.length()) > MAX_AREA) {
      throw new DomainException("deliveryArea must be at most " + MAX_AREA + " characters.");
    }
    if (tidy.codePoints().anyMatch(Character::isISOControl)) {
      throw new DomainException("deliveryArea can't contain control characters.");
    }
    return tidy;
  }

  /**
   * A fingerprint of what was asked, so a retry with the same buyerRef is recognised: the same
   * products and quantities in any order, the same area (ignoring case and spaces) and the same
   * notes.
   */
  public static String fingerprint(
      List<RequestedItem> items, @Nullable String area, @Nullable String notes) {
    String lines =
        items.stream()
            .sorted(java.util.Comparator.comparing(i -> i.productId().toString()))
            .map(i -> i.productId() + "x" + i.quantity())
            .reduce("", (a, b) -> a + b + ";");
    String text =
        lines
            + "|"
            + (area == null ? "" : area.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT))
            + "|"
            + (notes == null ? "" : notes);
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }
}
