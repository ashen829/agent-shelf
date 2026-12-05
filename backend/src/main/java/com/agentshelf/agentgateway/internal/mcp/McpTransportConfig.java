package com.agentshelf.agentgateway.internal.mcp;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityValidator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStatelessServerTransport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

/**
 * Hands the signed-in agent from the security chain to the MCP tools, and turns away calls that
 * come from a browser page (an {@code Origin} header) unless that origin is allowed. Agents are not
 * browsers, so none is allowed by default.
 */
@ConditionalOnProperty(name = "agentshelf.agentgateway.enabled", havingValue = "true")
@Configuration(proxyBeanMethods = false)
class McpTransportConfig {

  /** Key of the agent in the {@link McpTransportContext}. */
  static final String AGENT_KEY = "agentshelf.agent";

  /** Request attribute the security chain sets (see AgentKeyFilter). */
  private static final String PRINCIPAL_ATTRIBUTE =
      "com.agentshelf.agentgateway.internal.security.AgentKeyFilter.PRINCIPAL";

  @Bean
  McpServerCustomizer<WebMvcStatelessServerTransport.Builder> agentContext(
      @Value("${agentshelf.agentgateway.allowed-origins:}") List<String> allowedOrigins) {
    Set<String> origins =
        allowedOrigins.stream()
            .map(String::strip)
            .filter(o -> !o.isEmpty())
            .collect(Collectors.toSet());
    return builder ->
        builder
            .contextExtractor(request -> {
              Object agent = request.servletRequest().getAttribute(PRINCIPAL_ATTRIBUTE);
              return agent == null
                  ? McpTransportContext.EMPTY
                  : McpTransportContext.create(Map.of(AGENT_KEY, agent));
            })
            .securityValidator(originCheck(origins));
  }

  static ServerTransportSecurityValidator originCheck(Set<String> allowedOrigins) {
    return headers -> {
      for (Map.Entry<String, List<String>> header : headers.entrySet()) {
        if (header.getKey().equalsIgnoreCase(HttpHeaders.ORIGIN)) {
          for (String origin : header.getValue()) {
            if (!allowedOrigins.contains(origin)) {
              throw new ServerTransportSecurityException(403, "Origin not allowed");
            }
          }
        }
      }
    };
  }
}
