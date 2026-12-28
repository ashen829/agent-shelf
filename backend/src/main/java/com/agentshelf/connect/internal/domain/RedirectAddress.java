package com.agentshelf.connect.internal.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** An address that a client may have the buyer sent back to. */
public final class RedirectAddress {

  private static final int MAX = 500;
  private static final Set<String> THIS_COMPUTER = Set.of("localhost", "127.0.0.1");

  private RedirectAddress() {}

  /** HTTPS, or plain HTTP to the buyer's own computer. */
  public static boolean isAllowed(String address) {
    return parse(address).isPresent();
  }

  /** Whether the address is one of these. Only the port may differ, on the buyer's own computer. */
  public static boolean matches(Collection<String> registered, @Nullable String address) {
    if (address == null) {
      return false;
    }
    Optional<URI> asked = parse(address);
    if (asked.isEmpty()) {
      return false;
    }
    if (registered.contains(address)) {
      return true;
    }
    return isThisComputer(address)
        && registered.stream()
            .map(RedirectAddress::parse)
            .flatMap(Optional::stream)
            .anyMatch(uri -> withoutPort(uri).equals(withoutPort(asked.get())));
  }

  public static boolean isThisComputer(String address) {
    return parse(address).map(uri -> THIS_COMPUTER.contains(uri.getHost())).orElse(false);
  }

  public static String host(String address) {
    return parse(address).map(URI::getHost).orElse("");
  }

  private static String withoutPort(URI uri) {
    return uri.getScheme()
        + "://"
        + uri.getHost()
        + uri.getRawPath()
        + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
  }

  private static Optional<URI> parse(String address) {
    if (address.length() > MAX) {
      return Optional.empty();
    }
    try {
      URI uri = new URI(address);
      String host = uri.getHost();
      if (host == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
        return Optional.empty();
      }
      boolean allowed =
          "https".equals(uri.getScheme())
              || ("http".equals(uri.getScheme()) && THIS_COMPUTER.contains(host));
      return allowed ? Optional.of(uri) : Optional.empty();
    } catch (URISyntaxException e) {
      return Optional.empty();
    }
  }
}
