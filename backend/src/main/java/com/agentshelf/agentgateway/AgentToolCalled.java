package com.agentshelf.agentgateway;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An agent called an MCP tool. Published after every call, refused ones too, because what agents
 * asked for is what the insights module learns from. {@code query} and {@code category} are the
 * agent's own text: untrusted data, kept short and free of control characters. {@code agentName} is
 * the name the supplier gave the agent key.
 */
public record AgentToolCalled(
    UUID supplierId,
    UUID agentId,
    String agentName,
    String tool,
    @Nullable String query,
    @Nullable String category,
    @Nullable Integer resultCount,
    Outcome outcome,
    long durationMs,
    Instant at) {

  /** How a call ended. */
  public enum Outcome {
    OK,
    /** An input was out of range or malformed. */
    REFUSED,
    /** The product asked for isn't one the agent may read. */
    NOT_FOUND
  }

  public static final int MAX_TEXT = 200;

  public AgentToolCalled {
    agentName = Objects.requireNonNullElse(clean(agentName), "Unknown agent");
    query = clean(query);
    category = clean(category);
  }

  private static @Nullable String clean(@Nullable String text) {
    if (text == null) {
      return null;
    }
    String tidy =
        text.codePoints()
            .map(c -> Character.isISOControl(c) ? ' ' : c)
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString()
            .strip();
    if (tidy.codePointCount(0, tidy.length()) > MAX_TEXT) {
      tidy = tidy.substring(0, tidy.offsetByCodePoints(0, MAX_TEXT));
    }
    return tidy.isEmpty() ? null : tidy;
  }
}
