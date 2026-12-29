package com.agentshelf.agentgateway.internal.mcp;

import com.agentshelf.connect.ConnectApi;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.ai.mcp.annotation.context.MetaProvider;

/**
 * What a buyer must have allowed for each tool (ADR 0028). Also told to assistants in the tool list
 * ({@code securitySchemes}), as ChatGPT expects. Agent keys open every tool.
 */
final class ToolScopes {

  private static final Set<String> QUOTE_TOOLS = Set.of("request_quote", "get_quote_status");

  private ToolScopes() {}

  static String of(String tool) {
    return QUOTE_TOOLS.contains(tool) ? ConnectApi.QUOTES_WRITE : ConnectApi.CATALOG_READ;
  }

  private static Map<String, Object> meta(String scope) {
    return Map.of("securitySchemes", List.of(Map.of("type", "oauth2", "scopes", List.of(scope))));
  }

  /** For tools that read products. */
  public static final class Catalog implements MetaProvider {
    @Override
    public Map<String, Object> getMeta() {
      return meta(ConnectApi.CATALOG_READ);
    }
  }

  /** For tools about quotes. */
  public static final class Quotes implements MetaProvider {
    @Override
    public Map<String, Object> getMeta() {
      return meta(ConnectApi.QUOTES_WRITE);
    }
  }
}
