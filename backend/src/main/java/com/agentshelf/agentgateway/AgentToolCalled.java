package com.agentshelf.agentgateway;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An agent called an MCP tool. Published after every call, refused ones too, because what agents
 * asked for is what the insights module learns from. {@code query} and {@code category} are the
 * agent's own text: untrusted data, kept short and free of control characters, and so are {@code
 * filters}, field key to what was asked for ("Diesel", "at least 2018"). {@code nearPlace} says
 * whether the search was near a place; the place itself is not kept. {@code agentName} is the name
 * the supplier gave the agent key.
 */
public record AgentToolCalled(
    UUID supplierId,
    UUID agentId,
    String agentName,
    String tool,
    @Nullable String query,
    @Nullable String category,
    Map<String, String> filters,
    boolean nearPlace,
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
    NOT_FOUND,
    /** Something broke on our side. */
    FAILED
  }

  /** The agent ID of every call from the marketplace: suppliers don't learn who looked. */
  public static final UUID MARKETPLACE = new UUID(0, 0);

  public static final int MAX_TEXT = 200;
  public static final int MAX_FILTERS = 10;
  public static final int MAX_FILTER_KEY = 40;
  public static final int MAX_FILTER_VALUE = 100;

  public AgentToolCalled {
    agentName = Objects.requireNonNullElse(clean(agentName), "Unknown agent");
    query = clean(query);
    category = clean(category);
    filters = cleanFilters(filters);
  }

  private static Map<String, String> cleanFilters(Map<String, String> raw) {
    Map<String, String> tidy = new LinkedHashMap<>();
    for (Map.Entry<String, String> filter : raw.entrySet()) {
      String key = clean(filter.getKey(), MAX_FILTER_KEY);
      String value = clean(filter.getValue(), MAX_FILTER_VALUE);
      if (key != null && value != null && tidy.size() < MAX_FILTERS) {
        tidy.put(key, value);
      }
    }
    return Collections.unmodifiableMap(tidy);
  }

  private static @Nullable String clean(@Nullable String text) {
    return clean(text, MAX_TEXT);
  }

  private static @Nullable String clean(@Nullable String text, int max) {
    if (text == null) {
      return null;
    }
    String tidy =
        text.codePoints()
            .map(c -> Character.isISOControl(c) ? ' ' : c)
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString()
            .strip();
    if (tidy.codePointCount(0, tidy.length()) > max) {
      tidy = tidy.substring(0, tidy.offsetByCodePoints(0, max));
    }
    return tidy.isEmpty() ? null : tidy;
  }
}
