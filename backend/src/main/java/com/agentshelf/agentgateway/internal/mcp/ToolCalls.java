package com.agentshelf.agentgateway.internal.mcp;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import com.agentshelf.agentgateway.internal.application.AgentNotFoundException;
import com.agentshelf.agentgateway.internal.application.OfSupplier;
import com.agentshelf.agentgateway.internal.application.SearchRequest;
import com.agentshelf.agentgateway.internal.application.SearchResult;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.connect.ConnectApi;
import com.agentshelf.shared.DomainException;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs one MCP tool call for every tool class: finds the agent, answers, and tells the rest of the
 * application what happened (a log line and an {@link AgentToolCalled} event). A refused input
 * becomes a tool error with the message once (the framework would repeat it); anything unexpected
 * is left to the framework, which reports it without internals. Each call is one observation: a
 * timer per tool and outcome, and a span (ADR 0026).
 */
@ConditionalOnProperty(name = "agentshelf.agentgateway.enabled", havingValue = "true")
@Component
class ToolCalls {

  private static final Logger log = LoggerFactory.getLogger(ToolCalls.class);

  private final JsonMapper json;
  private final ApplicationEventPublisher events;
  private final ObservationRegistry observations;
  private final ConnectApi buyers;

  ToolCalls(
      JsonMapper json,
      ApplicationEventPublisher events,
      ObservationRegistry observations,
      ConnectApi buyers) {
    this.buyers = buyers;
    this.json = json;
    this.events = events;
    this.observations = observations;
  }

  CallToolResult answer(
      McpTransportContext context, String tool, Function<AgentPrincipal, Object> read) {
    return answer(context, tool, null, read);
  }

  /** As above for a search: what was asked for goes into the event, refused searches too. */
  CallToolResult answer(
      McpTransportContext context,
      String tool,
      @Nullable SearchRequest asked,
      Function<AgentPrincipal, Object> read) {
    AgentPrincipal agent = agent(context);
    long started = System.nanoTime();
    Outcome outcome = Outcome.OK;
    Integer count = null;
    UUID supplierId = agent instanceof AgentPrincipal.SupplierKey key ? key.supplierId() : null;
    Observation observation =
        Observation.start("agentshelf.mcp.call", observations).lowCardinalityKeyValue("tool", tool);
    try (Observation.Scope scope = observation.openScope()) {
      if (agent instanceof AgentPrincipal.BuyerAssistant b
          && !b.scopes().contains(ToolScopes.of(tool))) {
        outcome = Outcome.REFUSED;
        return notAllowed();
      }
      Object found = read.apply(agent);
      if (found instanceof OfSupplier<?> answer) {
        supplierId = answer.supplierId();
        found = answer.body();
      }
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
    } catch (QueryTimeoutException e) {
      outcome = Outcome.REFUSED;
      return error("That search takes too long. Use more words, a category or one supplier.");
    } catch (RuntimeException e) {
      // The MCP library would send the exception's own text, which can hold SQL, to the agent.
      outcome = Outcome.FAILED;
      observation.error(e);
      log.error("Tool {} failed", tool, e);
      return error("Something went wrong on our side. Try again later.");
    } finally {
      observation.lowCardinalityKeyValue("outcome", outcome.name()).stop();
      record(
          agent,
          supplierId,
          tool,
          asked,
          count,
          outcome,
          (System.nanoTime() - started) / 1_000_000);
    }
  }

  /** The buyer didn't allow this. The challenge lets the assistant ask them again. */
  private CallToolResult notAllowed() {
    return CallToolResult.builder()
        .addTextContent(
            "You did not allow this assistant to do that. Connect it again and allow it.")
        .isError(true)
        .meta(Map.of("mcp/www_authenticate", List.of(buyers.challenge("insufficient_scope"))))
        .build();
  }

  private static CallToolResult refused(DomainException e) {
    return error(String.valueOf(e.getMessage()));
  }

  private static CallToolResult error(String message) {
    return CallToolResult.builder().addTextContent(message).isError(true).build();
  }

  private void record(
      AgentPrincipal agent,
      @Nullable UUID supplierId,
      String tool,
      @Nullable SearchRequest asked,
      @Nullable Integer count,
      Outcome outcome,
      long millis) {
    log.info(
        "Agent tool call: agent={} tool={} outcome={} durationMs={}",
        agent.agentId(),
        tool,
        outcome,
        millis);
    if (supplierId == null) {
      // What a buyer looks for across suppliers is not one supplier's to see.
      return;
    }
    // A supplier learns that its products were looked at in the marketplace, not by whom.
    boolean key = agent instanceof AgentPrincipal.SupplierKey;
    try {
      events.publishEvent(
          new AgentToolCalled(
              supplierId,
              key ? agent.agentId() : AgentToolCalled.MARKETPLACE,
              key ? agent.name() : "Marketplace buyers",
              tool,
              asked == null ? null : asked.query(),
              asked == null ? null : asked.category(),
              asked == null ? Map.of() : asked.describedFilters(),
              asked != null && asked.nearPlace(),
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
