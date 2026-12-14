package com.agentshelf.identity.internal.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The token in a sign-up link: 32 random bytes, URL-safe Base64 (43 characters). Only its SHA-256
 * hash is stored. A fast hash is right: the token is 256 random bits, so there is nothing to guess.
 */
public final class SignupTokens {

  private static final Pattern SHAPE = Pattern.compile("[A-Za-z0-9_-]{43}");
  private static final SecureRandom RANDOM = new SecureRandom();

  private SignupTokens() {}

  /** A new token. It goes into the email only; never stored or logged. */
  public static String newToken() {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  /** Whether the text looks like a token at all (checked before any lookup). */
  public static boolean looksValid(String token) {
    return SHAPE.matcher(token).matches();
  }

  public static String hash(String token) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
