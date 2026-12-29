package com.agentshelf.shared;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

/** Counts people without an account by where they come from, without keeping the address. */
public final class NetworkAddress {

  private NetworkAddress() {}

  /**
   * Names a network in counters. Of an IPv6 address only the first half counts: one customer
   * usually has all addresses that share it.
   *
   * @param address an IP address as the web server gives it
   * @return a SHA-256 hash in hex
   */
  public static String hash(String address) {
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
}
