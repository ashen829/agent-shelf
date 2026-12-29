package com.agentshelf.identity.internal.application;

import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.persistence.TermsAcceptances;
import com.agentshelf.shared.DomainException;
import java.net.URI;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The buyer terms and the supplier agreement: where the current text is, and who accepted which
 * version (ADR 0033). Without the settings there is nothing to accept.
 */
@Service
public class Terms {

  /** The text people accept: its address and the version it has there now. */
  public record Text(String url, String version) {}

  static final String NOT_ACCEPTED = "Accept the terms to create your account.";
  static final String CHANGED = "The terms have just changed. Reload the page and read them again.";

  private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z.-]{1,40}");

  private final Map<AccountKind, Text> texts = new EnumMap<>(AccountKind.class);
  private final TermsAcceptances acceptances;

  Terms(
      TermsAcceptances acceptances,
      @Value("${agentshelf.site.supplier-agreement-url:}") String supplierUrl,
      @Value("${agentshelf.site.supplier-agreement-version:}") String supplierVersion,
      @Value("${agentshelf.site.buyer-terms-url:}") String buyerUrl,
      @Value("${agentshelf.site.buyer-terms-version:}") String buyerVersion) {
    this.acceptances = acceptances;
    put(AccountKind.SUPPLIER, "supplier-agreement", supplierUrl, supplierVersion);
    put(AccountKind.BUYER, "buyer-terms", buyerUrl, buyerVersion);
  }

  private void put(AccountKind kind, String setting, String rawUrl, String rawVersion) {
    String url = link(setting + "-url", rawUrl);
    String version = rawVersion.strip();
    if (url == null && version.isEmpty()) {
      return;
    }
    if (url == null || !VERSION.matcher(version).matches()) {
      throw new IllegalArgumentException(
          "agentshelf.site.%s-url and -version belong together; a version is up to 40 letters, digits, dots and dashes, for example 2027-02-01"
              .formatted(setting));
    }
    texts.put(kind, new Text(url, version));
  }

  /** The website puts these into links, so a mistyped setting stops the start instead. */
  public static @Nullable String link(String setting, String value) {
    if (value.isBlank()) {
      return null;
    }
    String url = value.strip();
    URI uri = URI.create(url);
    if (!"https".equals(uri.getScheme()) || uri.getHost() == null) {
      throw new IllegalArgumentException(
          "agentshelf.site." + setting + " must be a full https:// address");
    }
    return url;
  }

  /** The text to accept, or null when none is set. */
  public @Nullable Text current(AccountKind kind) {
    return texts.get(kind);
  }

  /** Refuses a sign-up that didn't accept the text as it is now. */
  void require(AccountKind kind, @Nullable String version) {
    Text current = current(kind);
    if (current == null) {
      return;
    }
    if (version == null) {
      throw new DomainException(NOT_ACCEPTED, "termsVersion");
    }
    if (!current.version().equals(version)) {
      throw new DomainException(CHANGED, "termsVersion");
    }
  }

  /** Notes that this account accepted the current text. */
  @Transactional
  public void accept(AccountKind kind, UUID accountId, @Nullable String version, Instant now) {
    require(kind, version);
    Text current = current(kind);
    if (current != null) {
      acceptances.add(kind, accountId, current.version(), now);
    }
  }

  /** The text this account hasn't accepted yet, or null when there is nothing to do. */
  @Transactional(readOnly = true)
  public @Nullable Text toAccept(AccountKind kind, UUID accountId) {
    Text current = current(kind);
    return current == null || acceptances.exists(kind, accountId, current.version())
        ? null
        : current;
  }
}
