package com.agentshelf.chat.internal.model;

import com.agentshelf.chat.internal.domain.TokenUsage;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stand-in for Claude in the browser end-to-end tests and the load test: active only in the {@code
 * e2e} profile, never in staging or production. It searches for the words after "find" and names
 * the first two products, or after "ask for 5" and suggests a request for 5 of the first one,
 * without any network call.
 */
@Component
@Profile("e2e")
class E2eChatModel implements ChatModel {

  private static final Pattern WANTED = Pattern.compile("(?i)(?:find|ask for (\\d{1,6})) (.+)");
  private static final Pattern PRODUCT = Pattern.compile("\"product\":\"(p\\d+)\"");
  private static final TokenUsage USAGE = new TokenUsage(500, 60, 2_000, 0);

  private final Duration stepTime;

  /**
   * @param stepTime how long each call takes; the load test sets what Claude usually needs
   */
  E2eChatModel(@Value("${agentshelf.chat.e2e-step-time:0s}") Duration stepTime) {
    this.stepTime = stepTime;
  }

  @Override
  public String modelName() {
    return "e2e-model";
  }

  @Override
  public Answering start(
      String instructions, List<ToolSpec> tools, List<Exchange> history, String question) {
    Matcher wanted = WANTED.matcher(question);
    if (!wanted.find()) {
      return (results, mayUseTools, limit, onText) -> {
        onText.accept("Tell me what to find, for example: find rice.");
        return new Step(End.DONE, List.of(), USAGE);
      };
    }
    String quantity = wanted.group(1);
    int[] step = {0};
    return (results, mayUseTools, limit, onText) -> {
      think();
      if (step[0]++ == 0) {
        onText.accept("Let me look.");
        return uses("search_products", Map.of("query", wanted.group(2)));
      }
      if (step[0] == 2 && quantity != null && results.getFirst().content().contains("\"p1\"")) {
        return uses(
            "suggest_request",
            Map.of(
                "items", List.of(Map.of("product", "p1", "quantity", Integer.valueOf(quantity)))));
      }
      if (step[0] == 3) {
        onText.accept("Check the request below and send it yourself.");
      } else {
        answer(results.getFirst(), onText);
      }
      return new Step(End.DONE, List.of(), USAGE);
    };
  }

  private void think() {
    try {
      Thread.sleep(stepTime);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private static Step uses(String tool, Map<String, Object> input) {
    return new Step(End.TOOLS, List.of(new ToolCall("call-1", tool, Map.copyOf(input))), USAGE);
  }

  private static void answer(ToolResult result, Consumer<String> onText) {
    List<String> numbers =
        PRODUCT.matcher(result.content()).results().limit(2).map(m -> m.group(1)).toList();
    if (numbers.isEmpty()) {
      onText.accept("I found nothing like that.");
      return;
    }
    onText.accept("I found " + (numbers.size() == 1 ? "this" : "these") + " for you");
    numbers.forEach(n -> onText.accept(" [" + n + "]"));
    onText.accept(".");
  }
}
