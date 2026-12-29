package com.agentshelf.chat.internal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.chat.internal.domain.TokenUsage;
import com.agentshelf.chat.internal.model.ChatModel.Answering;
import com.agentshelf.chat.internal.model.ChatModel.End;
import com.agentshelf.chat.internal.model.ChatModel.Exchange;
import com.agentshelf.chat.internal.model.ChatModel.Step;
import com.agentshelf.chat.internal.model.ChatModel.ToolResult;
import com.agentshelf.chat.internal.model.ChatModel.ToolSpec;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Against a stand-in for the Messages API on a local port. Never the real one. */
class ClaudeChatModelTest {

  private static final Duration LIMIT = Duration.ofSeconds(10);

  private final JsonMapper json = JsonMapper.builder().build();
  private final List<JsonNode> requests = new CopyOnWriteArrayList<>();
  private final Queue<String> answers = new ConcurrentLinkedQueue<>();
  private final List<String> text = new ArrayList<>();
  private HttpServer server;
  private ClaudeChatModel model;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
    server.createContext(
        "/v1/messages",
        exchange -> {
          requests.add(json.readTree(exchange.getRequestBody().readAllBytes()));
          String answer = answers.poll();
          if (answer == null) {
            byte[] error =
                """
                {"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}
                """
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(529, error.length);
            exchange.getResponseBody().write(error);
          } else {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write(answer.getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            if (answer.endsWith(": waiting\n\n")) {
              try {
                Thread.sleep(5_000);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
              }
            }
          }
          exchange.close();
        });
    server.start();
    model =
        new ClaudeChatModel(
            AnthropicOkHttpClient.builder()
                .apiKey("test-key")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .maxRetries(0)
                .build(),
            "claude-haiku-5-5");
  }

  @AfterEach
  void stop() {
    model.close();
    server.stop(0);
  }

  private static String event(String type, String fields) {
    return "event: %s\ndata: {\"type\":\"%s\"%s}\n\n".formatted(type, type, fields);
  }

  private static String begin() {
    return event(
        "message_start",
        """
        ,"message":{"id":"msg_1","type":"message","role":"assistant","model":"claude-haiku-5-5",\
        "content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":10,\
        "output_tokens":1,"cache_read_input_tokens":700,"cache_creation_input_tokens":30}}\
        """);
  }

  private static String block(int index, String start, String... deltas) {
    StringBuilder events =
        new StringBuilder(
            event("content_block_start", ",\"index\":" + index + ",\"content_block\":" + start));
    for (String delta : deltas) {
      events.append(event("content_block_delta", ",\"index\":" + index + ",\"delta\":" + delta));
    }
    return events + event("content_block_stop", ",\"index\":" + index);
  }

  private static String end(String reason) {
    return event(
            "message_delta",
            """
            ,"delta":{"stop_reason":"%s","stop_sequence":null},"usage":{"output_tokens":42}\
            """
                .formatted(reason))
        + event("message_stop", "");
  }

  private static String words(int index, String... pieces) {
    String[] deltas = new String[pieces.length];
    for (int i = 0; i < pieces.length; i++) {
      deltas[i] = "{\"type\":\"text_delta\",\"text\":\"" + pieces[i] + "\"}";
    }
    return block(index, "{\"type\":\"text\",\"text\":\"\"}", deltas);
  }

  private Answering start(List<Exchange> history) {
    return model.start(
        "Be useful.",
        List.of(
            new ToolSpec(
                "search_products",
                "Find products.",
                Map.of("query", Map.of("type", "string")),
                List.of())),
        history,
        "Rice?");
  }

  private Step next(Answering answering, List<ToolResult> results, boolean tools) {
    return answering.next(results, tools, LIMIT, text::add);
  }

  @Test
  void asksForToolsAndGoesOnWithTheirResults() {
    answers.add(
        begin()
            + block(
                0,
                "{\"type\":\"thinking\",\"thinking\":\"\",\"signature\":\"\"}",
                "{\"type\":\"signature_delta\",\"signature\":\"sig-1\"}")
            + words(1, "Let me ", "look.")
            + block(
                2,
                """
                {"type":"tool_use","id":"toolu_1","name":"search_products","input":{}}\
                """,
                "{\"type\":\"input_json_delta\",\"partial_json\":\"{\\\"query\\\":\"}",
                "{\"type\":\"input_json_delta\",\"partial_json\":\" \\\"rice\\\"}\"}")
            + end("tool_use"));
    answers.add(begin() + words(0, "Here.") + end("end_turn"));
    Answering answering = start(List.of(new Exchange("Hello", "Hi")));

    Step first = next(answering, List.of(), true);

    assertThat(first.end()).isEqualTo(End.TOOLS);
    assertThat(first.usage()).isEqualTo(new TokenUsage(10, 42, 700, 30));
    assertThat(text).containsExactly("Let me ", "look.");
    assertThat(first.calls())
        .singleElement()
        .satisfies(call -> {
          assertThat(call.id()).isEqualTo("toolu_1");
          assertThat(call.tool()).isEqualTo("search_products");
          assertThat(call.input()).isEqualTo(Map.of("query", "rice"));
        });

    Step second = next(answering, List.of(new ToolResult("toolu_1", "{\"total\":0}", true)), false);

    assertThat(second.end()).isEqualTo(End.DONE);
    JsonNode request = requests.getFirst();
    assertThat(request.path("stream").asBoolean()).isTrue();
    assertThat(request.path("model").asString()).isEqualTo("claude-haiku-5-5");
    assertThat(request.path("max_tokens").asLong()).isEqualTo(ClaudeChatModel.MAX_TOKENS);
    assertThat(request.at("/output_config/effort").asString()).isEqualTo("low");
    assertThat(request.at("/system/0/cache_control/type").asString()).isEqualTo("ephemeral");
    assertThat(request.at("/tools/0/input_schema/properties/query/type").asString())
        .isEqualTo("string");
    assertThat(request.path("messages").valueStream().map(m -> m.path("role").asString()))
        .containsExactly("user", "assistant", "user");
    assertThat(request.has("temperature")).isFalse();

    JsonNode messages = requests.get(1).path("messages");
    assertThat(messages).hasSize(5);
    // The model's own message goes back unchanged, thinking included.
    assertThat(messages.at("/3/content/0/signature").asString()).isEqualTo("sig-1");
    assertThat(messages.at("/3/content/2/input/query").asString()).isEqualTo("rice");
    assertThat(messages.at("/4/content/0/type").asString()).isEqualTo("tool_result");
    assertThat(messages.at("/4/content/0/tool_use_id").asString()).isEqualTo("toolu_1");
    assertThat(messages.at("/4/content/0/is_error").asBoolean()).isTrue();
    assertThat(requests.get(1).at("/tool_choice/type").asString()).isEqualTo("none");
  }

  @Test
  void saysHowTheAnswerEnded() {
    answers.add(begin() + words(0, "Long") + end("max_tokens"));
    answers.add(begin() + end("refusal"));

    assertThat(next(start(List.of()), List.of(), true).end()).isEqualTo(End.CUT_OFF);
    assertThat(next(start(List.of()), List.of(), true).end()).isEqualTo(End.DECLINED);
  }

  @Test
  void aProviderThatFailsBecomesOneKindOfError() {
    assertThatThrownBy(() -> next(start(List.of()), List.of(), true))
        .isInstanceOf(ChatModelException.class);
  }

  @Test
  void aStreamThatStopsInTheMiddleIsAFailure() {
    answers.add(begin() + words(0, "Half"));

    assertThatThrownBy(() -> next(start(List.of()), List.of(), true))
        .isInstanceOf(ChatModelException.class);
    assertThat(text).containsExactly("Half");
  }

  @Test
  void doesNotWaitLongerThanItMay() {
    answers.add(begin() + words(0, "Slow") + ": waiting\n\n");
    long started = System.nanoTime();

    assertThatThrownBy(
            () -> start(List.of()).next(List.of(), true, Duration.ofMillis(700), text::add))
        .isInstanceOf(ChatModelException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(4));
  }
}
