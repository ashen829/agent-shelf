package com.agentshelf.connect.internal.domain;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * An assistant, as its own metadata document describes it.
 *
 * @param id the address of that document
 */
public record Client(String id, String name, List<String> redirectUris) {

  private static final int MAX_NAME = 60;
  private static final int MAX_REDIRECTS = 20;
  private static final Pattern HIDDEN = Pattern.compile("[\\p{C}\\p{Zl}\\p{Zp}]");

  public Client {
    redirectUris = List.copyOf(redirectUris);
  }

  /**
   * Checks what a document says. Its name is only shown as plain text, next to the host it came
   * from.
   *
   * @throws InvalidClientException if we can't use it
   */
  public static Client of(
      String id, @Nullable String documentId, @Nullable String name, List<String> redirectUris) {
    if (!id.equals(documentId)) {
      throw new InvalidClientException("client_id is not the document's own address");
    }
    if (redirectUris.isEmpty() || redirectUris.size() > MAX_REDIRECTS) {
      throw new InvalidClientException("redirect_uris must have 1 to 20 addresses");
    }
    if (!redirectUris.stream().allMatch(RedirectAddress::isAllowed)) {
      throw new InvalidClientException("a redirect address is not allowed");
    }
    return new Client(id, cleanName(id, name), redirectUris);
  }

  private static String cleanName(String id, @Nullable String name) {
    String clean = name == null ? "" : HIDDEN.matcher(name).replaceAll("").strip();
    if (clean.isEmpty()) {
      return URI.create(id).getHost();
    }
    return clean.codePointCount(0, clean.length()) <= MAX_NAME
        ? clean
        : clean.substring(0, clean.offsetByCodePoints(0, MAX_NAME));
  }
}
