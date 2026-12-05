package com.agentshelf.agentgateway;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Talks to the MCP server like an AI agent would: with the official MCP client and an agent key.
 */
public final class McpTestSupport {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final String INITIALIZE =
      """
      {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {
        "protocolVersion": "2025-06-18", "capabilities": {},
        "clientInfo": {"name": "test", "version": "1"}}}
      """;

  private McpTestSupport() {}

  /** An initialised MCP client that sends {@code key} as its bearer key. Close it after use. */
  public static McpSyncClient client(int port, String key) {
    HttpClientStreamableHttpTransport transport =
        HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
            .endpoint("/mcp")
            .requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + key))
            .build();
    McpSyncClient client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(20)).build();
    client.initialize();
    return client;
  }

  /** Calls {@code search_products}; the result's text is JSON. */
  public static McpSchema.CallToolResult search(
      McpSyncClient client,
      String query,
      @Nullable String category,
      @Nullable Integer page,
      @Nullable Integer size) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("query", query);
    if (category != null) {
      arguments.put("category", category);
    }
    if (page != null) {
      arguments.put("page", page);
    }
    if (size != null) {
      arguments.put("size", size);
    }
    return client.callTool(new McpSchema.CallToolRequest("search_products", arguments));
  }

  public static McpSchema.CallToolResult search(McpSyncClient client, String query) {
    return search(client, query, null, null, null);
  }

  /** Calls any tool with arguments given as name, value, name, value... */
  public static McpSchema.CallToolResult call(
      McpSyncClient client, String tool, Object... namesAndValues) {
    Map<String, Object> arguments = new HashMap<>();
    for (int i = 0; i < namesAndValues.length; i += 2) {
      arguments.put((String) namesAndValues[i], namesAndValues[i + 1]);
    }
    return client.callTool(new McpSchema.CallToolRequest(tool, arguments));
  }

  /** The JSON a successful tool call returned. */
  public static JsonNode json(McpSchema.CallToolResult result) {
    return JSON.readTree(text(result));
  }

  public static String text(McpSchema.CallToolResult result) {
    return ((McpSchema.TextContent) result.content().getFirst()).text();
  }

  /** A raw {@code initialize} call, to look at the HTTP answer to a key (or a missing one). */
  public static HttpResponse<String> rawInitialize(
      int port, @Nullable String authorization, @Nullable String origin, @Nullable String cookie) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .POST(HttpRequest.BodyPublishers.ofString(INITIALIZE));
    if (authorization != null) {
      request.header("Authorization", authorization);
    }
    if (origin != null) {
      request.header("Origin", origin);
    }
    if (cookie != null) {
      request.header("Cookie", cookie);
    }
    try {
      return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }
}
