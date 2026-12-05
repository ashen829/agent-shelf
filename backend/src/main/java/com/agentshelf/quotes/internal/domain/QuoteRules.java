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
