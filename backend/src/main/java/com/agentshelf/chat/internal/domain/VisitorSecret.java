package com.agentshelf.chat.internal.domain;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The random value that a visitor's browser keeps. Whoever has it can read the visitor's chats, so
 * we store only its hash.
 */
public record VisitorSecret(String value) {

  /** The longest that browsers keep a cookie. Each question starts it again. */
  public static final Duration LIFETIME = Duration.ofDays(400);

  private static final int BYTES = 32;
  private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
  private static final SecureRandom RANDOM = new SecureRandom();

  public static VisitorSecret create() {
    byte[] bytes = new byte[BYTES];
    RANDOM.nextBytes(bytes);
    return new VisitorSecret(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
  }

  /** What a browser sent, if it can be one of ours. */
  public static Optional<VisitorSecret> of(@Nullable String cookie) {
    return cookie != null && FORMAT.matcher(cookie).matches()
        ? Optional.of(new VisitorSecret(cookie))
        : Optional.empty();
  }

  public ChatOwner.Visitor owner() {
    return new ChatOwner.Visitor(hash(value.getBytes(StandardCharsets.UTF_8)));
  }

  /**
   * Names a network in the counters without its address. Of an IPv6 address only the first half
   * counts: one customer usually has all addresses that share it.
   *
   * @param address an IP address as the web server gives it
   */
  public static String network(String address) {
    try {
      InetAddress ip = InetAddress.ofLiteral(address);
      byte[] bytes = ip.getAddress();
      return hash(ip instanceof Inet6Address ? Arrays.copyOf(bytes, 8) : bytes);
    } catch (IllegalArgumentException e) {
      // Something a proxy wrote. Whatever it is, it is counted as it is.
      return hash(address.getBytes(StandardCharsets.UTF_8));
    }
  }

  private static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  @Override
  public String toString() {
    return "VisitorSecret[hidden]";
  }
}
