package com.agentshelf.chat.internal.web;

import com.agentshelf.chat.internal.application.ChatListener;
import com.agentshelf.chat.internal.application.ChatService;
import com.agentshelf.chat.internal.web.ChatDtos.ChatEvent;
import com.agentshelf.chat.internal.web.ChatDtos.ChatTurn;
import com.agentshelf.chat.internal.web.ChatDtos.Lookup;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes the events of one answer. When the reader has gone, the rest is not sent, but the answer
 * is still written and saved: it is there when they come back.
 */
class ChatStream implements ChatListener {

  private final HttpServletResponse response;
  private final JsonMapper json;
  private final @Nullable ResponseCookie cookie;
  private boolean gone;

  /**
   * @param cookie goes along when the question is accepted, so a refused one leaves no trace
   */
  ChatStream(HttpServletResponse response, JsonMapper json, @Nullable ResponseCookie cookie) {
    this.cookie = cookie;
    this.response = response;
    this.json = json;
  }

  @Override
  public void started(UUID chatId, UUID questionId, String title) {
    response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.setHeader("Cache-Control", "no-store");
    // Tells nginx to pass each event on at once.
    response.setHeader("X-Accel-Buffering", "no");
    if (cookie != null) {
      response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
    send(ChatEvent.started(chatId, questionId, title));
  }

  @Override
  public void working(String tool) {
    Lookup lookup =
        switch (tool) {
          case "list_categories" -> Lookup.CATEGORIES;
          case "get_product" -> Lookup.PRODUCT;
          case "get_price" -> Lookup.PRICE;
          case "suggest_request" -> Lookup.REQUEST;
          default -> Lookup.PRODUCTS;
        };
    send(ChatEvent.working(lookup));
  }

  @Override
  public void text(String piece) {
    send(ChatEvent.text(piece));
  }

  void done(ChatService.Answered a) {
    send(ChatEvent.done(ChatTurn.of(a.turn()), a.questionsLeft(), a.full()));
  }

  void send(ChatEvent event) {
    if (gone) {
      return;
    }
    try {
      // JSON has no line breaks, so an event is always one data line.
      byte[] line =
          ("data: " + json.writeValueAsString(event) + "\n\n").getBytes(StandardCharsets.UTF_8);
      response.getOutputStream().write(line);
      response.flushBuffer();
    } catch (IOException e) {
      gone = true;
    }
  }
}
