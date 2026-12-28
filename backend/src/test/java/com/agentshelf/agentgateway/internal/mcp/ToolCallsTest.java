package com.agentshelf.agentgateway.internal.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import com.agentshelf.agentgateway.internal.security.AgentPrincipal;
import com.agentshelf.connect.ConnectApi;
import com.agentshelf.shared.DomainException;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import tools.jackson.databind.json.JsonMapper;

class ToolCallsTest {

  private static final McpTransportContext AGENT =
      McpTransportContext.create(
          Map.of(
              McpTransportConfig.AGENT_KEY,
              new AgentPrincipal.SupplierKey(UUID.randomUUID(), "Bot", UUID.randomUUID())));

  private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
  private final List<Outcome> published = new ArrayList<>();
  private ToolCalls calls;

  @BeforeEach
  void setUp() {
    ObservationRegistry observations = ObservationRegistry.create();
    observations.observationConfig().observationHandler(new DefaultMeterObservationHandler(meters));
    calls =
        new ToolCalls(
            JsonMapper.builder().build(),
            event -> published.add(((AgentToolCalled) event).outcome()),
            observations,
            mock(ConnectApi.class));
  }

  private long timed(String outcome) {
    return meters
        .get("agentshelf.mcp.call")
        .tags("tool", "get_price", "outcome", outcome)
        .timer()
        .count();
  }

  @Test
  void anAnsweredCallIsTimedAndPublishedAsOk() {
    calls.answer(AGENT, "get_price", agent -> Map.of("price", "10"));

    assertThat(published).containsExactly(Outcome.OK);
    assertThat(timed("OK")).isEqualTo(1);
  }

  @Test
  void aRefusedCallIsNotCountedAsAFailure() {
    calls.answer(
        AGENT,
        "get_price",
        agent -> {
          throw new DomainException("Quantity must be at least 1.");
        });

    assertThat(published).containsExactly(Outcome.REFUSED);
    assertThat(timed("REFUSED")).isEqualTo(1);
  }

  @Test
  void anUnexpectedErrorIsRecordedAndTellsTheAgentNothing() {
    CallToolResult result =
        calls.answer(
            AGENT,
            "get_price",
            agent -> {
              throw new IllegalStateException("SELECT secret FROM table");
            });

    assertThat(result.isError()).isEqualTo(Boolean.TRUE);
    assertThat(result.content().toString())
        .contains("Something went wrong")
        .doesNotContain("SELECT");

    assertThat(published).containsExactly(Outcome.FAILED);
    assertThat(timed("FAILED")).isEqualTo(1);
  }

  @Test
  void aSearchThatTakesTooLongSaysWhatToDo() {
    CallToolResult result =
        calls.answer(
            AGENT,
            "search_products",
            agent -> {
              throw new QueryTimeoutException("canceling statement due to statement timeout");
            });

    assertThat(result.isError()).isEqualTo(Boolean.TRUE);
    assertThat(result.content().toString()).contains("takes too long").doesNotContain("statement");
    assertThat(published).containsExactly(Outcome.REFUSED);
  }
}
