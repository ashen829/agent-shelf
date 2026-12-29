package com.agentshelf.chat.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.agentshelf.agentgateway.MarketAudience;
import com.agentshelf.chat.FakeChatModel;
import com.agentshelf.chat.internal.domain.QuestionStatus;
import com.agentshelf.chat.internal.model.ChatModel.ToolResult;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AnswerWriterTest {

  private final ChatTools tools = mock(ChatTools.class);
  private final FakeChatModel model = new FakeChatModel();

  private AnswerWriter.Written write() {
    return new AnswerWriter(tools)
        .write(
            model.start("", List.of(), List.of(), "Question"),
            new FoundProducts(List.of(UUID.randomUUID())),
            MarketAudience.VISITOR,
            Duration.ofSeconds(10),
            mock(ChatListener.class));
  }

  @Test
  void anAnswerReadsOnlySoMuch() {
    when(tools.run(any(), any(), any()))
        .thenReturn(new ToolResult("call", "x".repeat(AnswerWriter.MAX_READ * 2), false));
    model
        .uses("get_product", Map.of("product", "p1"))
        .uses("get_product", Map.of("product", "p1"))
        .says("Enough.");

    AnswerWriter.Written written = write();

    // The second one would be too much: the model is told so and has to answer.
    assertThat(model.results.get(1).getFirst().failed()).isFalse();
    assertThat(model.results.get(2).getFirst().failed()).isTrue();
    assertThat(model.mayUseTools).containsExactly(true, true, false);
    assertThat(written.status()).isEqualTo(QuestionStatus.ANSWERED);
    assertThat(written.text()).isEqualTo("Enough.");
  }

  @Test
  void triesOnceAgainAndCountsWhatWasLost() {
    when(tools.run(any(), any(), any())).thenReturn(new ToolResult("call", "found", false));
    model.uses("list_categories", Map.of()).fails().says("Here.");

    AnswerWriter.Written written = write();

    assertThat(written.status()).isEqualTo(QuestionStatus.ANSWERED);
    assertThat(written.unknownCalls()).isEqualTo(1);
    // The model has the results already.
    assertThat(model.results.get(1)).hasSize(1);
    assertThat(model.results.get(2)).isEmpty();

    model.fails().fails();
    assertThat(write().unknownCalls()).isEqualTo(2);
  }

  @Test
  void doesNotTryAgainInTheMiddleOfASentence() {
    model.fails("I think");

    AnswerWriter.Written written = write();

    assertThat(written.status()).isEqualTo(QuestionStatus.FAILED);
    assertThat(written.unknownCalls()).isEqualTo(1);
  }

  @Test
  void productsWithoutAWordAreAnAnswer() {
    model.says("[p1]");

    AnswerWriter.Written written = write();

    assertThat(written.status()).isEqualTo(QuestionStatus.ANSWERED);
    assertThat(written.shown()).containsExactly(1);
  }
}
