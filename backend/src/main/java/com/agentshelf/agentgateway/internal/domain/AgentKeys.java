package com.agentshelf.agentgateway.internal.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Buyer agent API keys: {@code ash_} followed by 32 random bytes (URL-safe Base64). The key is
 * shown to the supplier once; only its SHA-256 hash is stored. A fast hash is right here: the key
 * is 256 random bits, so there is nothing to guess, and the hash is computed on every call.
 */
public final class AgentKeys {

  public static final String PREFIX = "ash_";

  /** Characters of the key shown in the dashboard, to tell keys apart. */
  static final int SHOWN_CHARS = 8;

  private static final int RANDOM_BYTES = 32;
  private static final int LENGTH = PREFIX.length() + 43;
  private static final Pattern SHAPE = Pattern.compile("ash_[A-Za-z0-9_-]{43}");
  private static final SecureRandom RANDOM = new SecureRandom();

  private AgentKeys() {}

  /** A new key and what is stored about it. {@code key} is never stored or logged. */
  public record NewKey(String key, String prefix, String hash) {
    @Override
    public String toString() {
      return "NewKey[prefix=" + prefix + "]";
    }
  }

  public static NewKey generate() {
    byte[] bytes = new byte[RANDOM_BYTES];
    RANDOM.nextBytes(bytes);
    String key = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    return new NewKey(key, key.substring(0, SHOWN_CHARS), hash(key));
  }

  /** True if the text has the shape of a key: lets the server turn away garbage without a query. */
  public static boolean looksLikeKey(String text) {
    return text.length() == LENGTH && SHAPE.matcher(text).matches();
  }

  /** The lower-case hex SHA-256 of the key, as stored. */
  public static String hash(String key) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is always available", e);
    }
  }
}
