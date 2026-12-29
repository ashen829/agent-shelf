package com.agentshelf.chat.internal.model;

import com.agentshelf.chat.internal.domain.TokenUsage;
import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicException;
import com.anthropic.helpers.MessageAccumulator;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolChoiceNone;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.Usage;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Claude adapter for {@link ChatModel}: the Messages API at low effort, streamed. Tools and
 * instructions are the same for every question, so they are cached, and so is what an answer read
 * so far, because each step sends it again. Messages are only ever added within an answer, which
 * keeps the model's own thinking valid.
 */
public class ClaudeChatModel implements ChatModel, AutoCloseable {

  /** Room for thinking at low effort and a short answer. */
  public static final long MAX_TOKENS = 3_000;

  private final AnthropicClient client;
  private final String model;

  public ClaudeChatModel(AnthropicClient client, String model) {
    this.client = client;
    this.model = model;
  }

  /** Spring calls this on shutdown: releases the HTTP client's threads and connections. */
  @Override
  public void close() {
    client.close();
  }

  @Override
  public String modelName() {
    return model;
  }

  @Override
  public Answering start(
      String instructions, List<ToolSpec> tools, List<Exchange> history, String question) {
    MessageCreateParams.Builder request =
        MessageCreateParams.builder()
            .model(model)
            .maxTokens(MAX_TOKENS)
            .cacheControl(CacheControlEphemeral.builder().build())
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .systemOfTextBlockParams(
                List.of(
                    TextBlockParam.builder()
                        .text(instructions)
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build()));
    tools.forEach(t -> request.addTool(tool(t)));
    for (Exchange earlier : history) {
      request.addUserMessage(earlier.question()).addAssistantMessage(earlier.answer());
    }
    request.addUserMessage(question);
    return new Conversation(request);
  }

  private static Tool tool(ToolSpec spec) {
    Tool.InputSchema.Properties.Builder properties = Tool.InputSchema.Properties.builder();
    spec.properties()
        .forEach((name, schema) -> properties.putAdditionalProperty(name, JsonValue.from(schema)));
    return Tool.builder()
        .name(spec.name())
        .description(spec.description())
        .inputSchema(
            Tool.InputSchema.builder()
                .properties(properties.build())
                .required(spec.required())
                .build())
        .build();
  }

  private final class Conversation implements Answering {

    private final MessageCreateParams.Builder request;

    Conversation(MessageCreateParams.Builder request) {
      this.request = request;
    }

    @Override
    public Step next(
        List<ToolResult> results, boolean mayUseTools, Duration limit, Consumer<String> onText) {
      if (!results.isEmpty()) {
        request.addMessage(
            MessageParam.ofUserOfContentBlockParams(
                results.stream().map(Conversation::block).toList()));
      }
      if (!mayUseTools) {
        request.toolChoice(ToolChoiceNone.builder().build());
      }
      MessageAccumulator answer = MessageAccumulator.create();
      RequestOptions options = RequestOptions.builder().timeout(limit).build();
      Message message;
      try (StreamResponse<RawMessageStreamEvent> events =
          client.messages().createStreaming(request.build(), options)) {
        events.stream()
            .peek(answer::accumulate)
            .flatMap(event -> event.contentBlockDelta().stream())
            .flatMap(delta -> delta.delta().text().stream())
            .forEach(text -> onText.accept(text.text()));
        message = answer.message();
      } catch (AnthropicException | IllegalStateException e) {
        // The second one: the stream ended in the middle of the answer.
        throw new ChatModelException("The AI provider failed.", e);
      }
      request.addMessage(message);
      End end = end(message.stopReason().orElse(null));
      return new Step(end, end == End.TOOLS ? calls(message) : List.of(), usage(message.usage()));
    }

    private static ContentBlockParam block(ToolResult result) {
      return ContentBlockParam.ofToolResult(
          ToolResultBlockParam.builder()
              .toolUseId(result.callId())
              .content(result.content())
              .isError(result.failed())
              .build());
    }
  }

  private static End end(@Nullable StopReason reason) {
    if (StopReason.TOOL_USE.equals(reason)) {
      return End.TOOLS;
    }
    if (StopReason.REFUSAL.equals(reason)) {
      return End.DECLINED;
    }
    return StopReason.END_TURN.equals(reason) ? End.DONE : End.CUT_OFF;
  }

  private static List<ToolCall> calls(Message message) {
    return message.content().stream()
        .flatMap(block -> block.toolUse().stream())
        .map(use -> new ToolCall(use.id(), use.name(), input(use._input())))
        .toList();
  }

  private static Map<String, @Nullable Object> input(JsonValue value) {
    Map<String, @Nullable Object> input = new LinkedHashMap<>();
    Map<?, ?> raw = value.convert(Map.class);
    if (raw != null) {
      raw.forEach((key, entry) -> input.put(String.valueOf(key), entry));
    }
    return input;
  }

  private static TokenUsage usage(Usage usage) {
    return new TokenUsage(
        usage.inputTokens(),
        usage.outputTokens(),
        usage.cacheReadInputTokens().orElse(0L),
        usage.cacheCreationInputTokens().orElse(0L));
  }
}
