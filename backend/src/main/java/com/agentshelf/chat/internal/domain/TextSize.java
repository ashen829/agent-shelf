package com.agentshelf.chat.internal.domain;

/**
 * How many tokens a text has at most, roughly. Plain letters take about a third of a token each;
 * other scripts and emoji take far more, so they are counted as two. It is a careful guess for
 * limits, never for prices.
 */
public final class TextSize {

  private TextSize() {}

  public static int tokens(String text) {
    long plain = text.chars().filter(c -> c < 128).count();
    return Math.toIntExact((plain + 2) / 3 + (text.length() - plain) * 2);
  }
}
