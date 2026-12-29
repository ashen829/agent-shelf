package com.agentshelf.chat.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.chat.FakeChatModel;
import com.agentshelf.chat.FakeChatModelConfig;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/** When the month's money is spent, the chat pauses and nothing is paid any more. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.chat.enabled=true",
      "agentshelf.chat.claude-key=never-used",
      "agentshelf.chat.monthly-budget-usd=0"
    })
@Import({TestcontainersConfiguration.class, FakeChatModelConfig.class})
class ChatBudgetIT {

  @LocalServerPort private int port;
  @Autowired private FakeChatModel model;

  @Test
  void theModelIsNotAskedWithoutMoney() {
    BrowserClient buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");

    HttpResponse<String> refused = buyer.post("/api/v1/chats/questions", "{\"text\": \"Hello\"}");

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.body()).contains("taking a break");
    assertThat(model.started).isEmpty();
    assertThat(buyer.get("/api/v1/chats").body()).contains("\"totalItems\":0");
    assertThat(buyer.get("/api/v1/chats/allowance").body()).contains("\"left\":50");
  }
}
