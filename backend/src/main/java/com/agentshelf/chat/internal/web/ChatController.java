package com.agentshelf.chat.internal.web;

import com.agentshelf.chat.internal.application.ChatService;
import com.agentshelf.chat.internal.domain.ChatOwner;
import com.agentshelf.chat.internal.web.ChatDtos.ChatAllowance;
import com.agentshelf.chat.internal.web.ChatDtos.ChatEvent;
import com.agentshelf.chat.internal.web.ChatDtos.ChatPage;
import com.agentshelf.chat.internal.web.ChatDtos.ChatQuestionRequest;
import com.agentshelf.chat.internal.web.ChatDtos.ChatResponse;
import com.agentshelf.chat.internal.web.ChatDtos.ChatTurn;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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

/** Every method asks for the signed-in buyer first: it fails for anyone else. */
@RestController
@RequestMapping("/api/v1/chats")
@Tag(name = "Chat", description = "Finding products by describing them (ADR 0034)")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in as a buyer",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "404",
    description = "No such chat, or the chat is not open",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class ChatController {

  private final ChatService chats;
  private final IdentityApi identity;
  private final JsonMapper json;

  ChatController(ChatService chats, IdentityApi identity, JsonMapper json) {
    this.chats = chats;
    this.identity = identity;
    this.json = json;
  }

  @Operation(operationId = "getChatAllowance", summary = "How many questions are left today")
  @ApiResponse(responseCode = "200", description = "The questions left")
  @GetMapping(path = "/allowance", produces = MediaType.APPLICATION_JSON_VALUE)
  ChatAllowance allowance() {
    ChatService.Allowance allowance = chats.allowance(owner());
    return new ChatAllowance(allowance.left(), allowance.perDay());
  }

  @Operation(operationId = "listChats", summary = "Past chats, the last used first")
  @ApiResponse(responseCode = "200", description = "A page of chats")
  @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  ChatPage list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return ChatPage.of(chats.chats(owner(), page, size));
  }

  @Operation(operationId = "getChat", summary = "One chat with all its questions and answers")
  @ApiResponse(responseCode = "200", description = "The chat")
  @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  ChatResponse chat(@PathVariable UUID id) {
    return ChatResponse.of(chats.chat(owner(), id));
  }

  @Operation(operationId = "deleteChat", summary = "Delete a chat for good")
  @ApiResponse(responseCode = "204", description = "Deleted")
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID id) {
    chats.delete(owner(), id);
  }

  /**
   * The answer is written into the response while the model works. A refusal before the first event
   * is an ordinary problem response, because nothing has been sent by then.
   */
  @Operation(
      operationId = "askChat",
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
  void ask(@Valid @RequestBody ChatQuestionRequest body, HttpServletResponse response) {
    ChatStream stream = new ChatStream(response, json);
    ChatService.Answered answered = chats.ask(owner(), body.chatId(), body.text(), stream);
    stream.send(
        ChatEvent.done(ChatTurn.of(answered.turn()), answered.questionsLeft(), answered.full()));
  }

  private ChatOwner owner() {
    return new ChatOwner(identity.currentBuyer().buyerId());
  }
}
