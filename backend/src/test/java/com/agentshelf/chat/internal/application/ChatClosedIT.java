package com.agentshelf.chat.internal.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.chat.internal.domain.ChatOwner;
import com.agentshelf.shared.NotFoundException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** The chat is off unless it is switched on. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ChatClosedIT {

  @Autowired private ChatService chats;

  @Test
  void nothingIsAnswered() {
    ChatOwner owner = new ChatOwner.Buyer(UUID.randomUUID());

    assertThatThrownBy(() -> chats.chats(owner, 0, 20)).isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> chats.allowance(new ChatService.Asker(owner, null)))
        .isInstanceOf(NotFoundException.class);
  }
}
