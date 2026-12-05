package com.agentshelf.agentgateway.internal.mcp;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import com.agentshelf.agentgateway.internal.application.AgentNotFoundException;
import com.agentshelf.agentgateway.internal.application.SearchResult;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.shared.DomainException;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.time.Instant;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs one MCP tool call for every tool class: finds the agent, answers, and tells the rest of the
 * application what happened (a log line and an {@link AgentToolCalled} event). A refused input
 * becomes a tool error with the message once (the framework would repeat it); anything unexpected
 * is left to the framework, which reports it without internals.
 */
@ConditionalOnProperty(name = "agentshelf.agentgateway.enabled", havingValue = "true")
@Component
class ToolCalls {

  private static final Logger log = LoggerFactory.getLogger(ToolCalls.class);

  private final JsonMapper json;
  private final ApplicationEventPublisher events;

  ToolCalls(JsonMapper json, ApplicationEventPublisher events) {
    this.json = json;
    this.events = events;
  }

  CallToolResult answer(
      McpTransportContext context,
      String tool,
      @Nullable String query,
      @Nullable String category,
      Function<AgentPrincipal, Object> read) {
    AgentPrincipal agent = agent(context);
    long started = System.nanoTime();
    Outcome outcome = Outcome.OK;
    Integer count = null;
    try {
      Object found = read.apply(agent);
      if (found instanceof SearchResult search) {
        count = (int) Math.min(search.totalProducts(), Integer.MAX_VALUE);
      }
      return CallToolResult.builder()
          .addTextContent(json.writeValueAsString(found))
          .structuredContent(found)
          .build();
    } catch (AgentNotFoundException e) {
      outcome = Outcome.NOT_FOUND;
      return refused(e);
    } catch (DomainException e) {
      outcome = Outcome.REFUSED;
      return refused(e);
    } finally {
      record(
          agent, tool, query, category, count, outcome, (System.nanoTime() - started) / 1_000_000);
    }
  }

  private static CallToolResult refused(DomainException e) {
    return CallToolResult.builder().addTextContent(e.getMessage()).isError(true).build();
  }

  private void record(
      AgentPrincipal agent,
      String tool,
      @Nullable String query,
      @Nullable String category,
      @Nullable Integer count,
      Outcome outcome,
      long millis) {
    log.info(
        "Agent tool call: agent={} tool={} outcome={} durationMs={}",
        agent.agentId(),
        tool,
        outcome,
        millis);
    try {
      events.publishEvent(
          new AgentToolCalled(
              agent.onlySupplier(),
              agent.agentId(),
              agent.name(),
              tool,
              query,
              category,
              count,
              outcome,
              millis,
              Instant.now()));
    } catch (RuntimeException e) {
      // Logging a call must never fail it.
      log.warn("Could not publish the event of a tool call", e);
    }
  }

  private static AgentPrincipal agent(McpTransportContext context) {
    Object agent = context.get(McpTransportConfig.AGENT_KEY);
    if (agent instanceof AgentPrincipal principal) {
      return principal;
    }
    throw new IllegalStateException("No agent on an authenticated MCP call");
  }
}
