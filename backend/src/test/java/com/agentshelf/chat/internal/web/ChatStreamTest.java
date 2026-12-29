package com.agentshelf.chat.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import java.io.IOException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class ChatStreamTest {

  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void eachEventIsOneLineWhateverTheTextIs() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    ChatStream stream = new ChatStream(response, json, null);
    stream.started(UUID.randomUUID(), UUID.randomUUID(), "Rice");
    stream.text("one\n\ndata: {\"type\":\"DONE\"}\n\n");

    assertThat(response.getContentType()).startsWith("text/event-stream");
    assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    assertThat(response.getContentAsString().split("\n\n")).hasSize(2);
  }

  @Test
  void aReaderWhoHasGoneDoesNotStopTheAnswer() {
    int[] writes = {0};
    ServletOutputStream closed =
        new ServletOutputStream() {
          @Override
          public boolean isReady() {
            return true;
          }

          @Override
          public void setWriteListener(WriteListener listener) {}

          @Override
          public void write(int b) throws IOException {
            writes[0]++;
            throw new IOException("Broken pipe");
          }
        };
    ChatStream stream =
        new ChatStream(
            new MockHttpServletResponse() {
              @Override
              public ServletOutputStream getOutputStream() {
                return closed;
              }
            },
            json,
            null);

    stream.started(UUID.randomUUID(), UUID.randomUUID(), "Rice");
    stream.text("still writing");

    assertThat(writes[0]).isEqualTo(1);
  }
}
