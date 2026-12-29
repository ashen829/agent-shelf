package com.agentshelf.chat.internal.web;

import com.agentshelf.chat.internal.application.ChatService;
import com.agentshelf.chat.internal.application.ChatService.Asker;
import com.agentshelf.chat.internal.domain.VisitorSecret;
import com.agentshelf.chat.internal.web.ChatDtos.ChatAllowance;
import com.agentshelf.chat.internal.web.ChatDtos.ChatEvent;
import com.agentshelf.chat.internal.web.ChatDtos.ChatPage;
import com.agentshelf.chat.internal.web.ChatDtos.ChatQuestionRequest;
import com.agentshelf.chat.internal.web.ChatDtos.ChatResponse;
import com.agentshelf.shared.NetworkAddress;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * The chat for people without an account, known by a cookie (ADR 0034). They see fewer products and
 * no prices, and the limits are lower.
 */
@RestController
@RequestMapping("/api/v1/visitor/chats")
@Tag(name = "Chat", description = "Finding products by describing them (ADR 0034)")
@ApiResponse(
    responseCode = "404",
    description = "No such chat, or the chat is not open for visitors",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class VisitorChatController {

  private final ChatService chats;
  private final JsonMapper json;

  VisitorChatController(ChatService chats, JsonMapper json) {
    this.chats = chats;
    this.json = json;
  }

  @Operation(operationId = "getVisitorChatAllowance", summary = "How many questions are left today")
  @ApiResponse(responseCode = "200", description = "The questions left")
  @GetMapping(path = "/allowance", produces = MediaType.APPLICATION_JSON_VALUE)
  ChatAllowance allowance(HttpServletRequest request) {
    return ChatAllowance.of(chats.allowance(asker(request, secret(request))));
  }

  @Operation(operationId = "listVisitorChats", summary = "Past chats, the last used first")
  @ApiResponse(responseCode = "200", description = "A page of chats")
  @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  ChatPage list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
      HttpServletRequest request) {
    return ChatPage.of(chats.chats(secret(request).owner(), page, size));
  }

  @Operation(
      operationId = "getVisitorChat",
      summary = "One chat with all its questions and answers")
  @ApiResponse(responseCode = "200", description = "The chat")
  @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  ChatResponse chat(@PathVariable UUID id, HttpServletRequest request) {
    return ChatResponse.of(chats.chat(secret(request).owner(), id));
  }

  @Operation(operationId = "deleteVisitorChat", summary = "Delete a chat for good")
  @ApiResponse(responseCode = "204", description = "Deleted")
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID id, HttpServletRequest request) {
    chats.delete(secret(request).owner(), id);
  }

  /**
   * The answer is written into the response while the model works. A refusal before the first event
   * is an ordinary problem response, because nothing has been sent by then.
   */
  @Operation(
      operationId = "askVisitorChat",
      summary = "Ask a question. The answer arrives as server-sent events")
  @ApiResponse(
      responseCode = "200",
      description = "Events; the data of each one is a ChatEvent",
      content =
          @Content(
              mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
              schema = @Schema(implementation = ChatEvent.class)))
  @ApiResponse(
      responseCode = "409",
      description = "The chat's last answer is still being written",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "Not a question, or the chat is full; the detail says why",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "A limit is reached; the detail says which, see also Retry-After",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/questions")
  void ask(
      @Valid @RequestBody ChatQuestionRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    VisitorSecret secret = secret(request);
    ChatStream stream = new ChatStream(response, json, VisitorCookie.write(request, secret));
    stream.done(chats.ask(asker(request, secret), body.chatId(), body.text(), stream));
  }

  private static Asker asker(HttpServletRequest request, VisitorSecret secret) {
    return new Asker(secret.owner(), NetworkAddress.hash(request.getRemoteAddr()));
  }

  /** Someone new gets a new secret, which has no chats yet. It is kept with the first question. */
  private static VisitorSecret secret(HttpServletRequest request) {
    return VisitorCookie.read(request).orElseGet(VisitorSecret::create);
  }
}
