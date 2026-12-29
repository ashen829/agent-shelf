package com.agentshelf.chat.internal.domain;

/** Tokens used for one answer, summed over its calls to the model. */
public record TokenUsage(long input, long output, long cacheRead, long cacheWrite) {

  public static final TokenUsage NONE = new TokenUsage(0, 0, 0, 0);

  public TokenUsage plus(TokenUsage other) {
    return new TokenUsage(
        input + other.input,
        output + other.output,
        cacheRead + other.cacheRead,
        cacheWrite + other.cacheWrite);
  }
}
