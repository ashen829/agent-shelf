package com.agentshelf.connect.internal.web;

import com.agentshelf.connect.internal.domain.Connection;
import com.agentshelf.connect.internal.security.ConsentDecisions.Asked;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Requests and responses of the connected assistants. */
final class ConnectDtos {

  private ConnectDtos() {}

  @Schema(description = "An assistant that asks to be connected")
  record ConnectionRequestResponse(
      @Schema(description = "The name the assistant gives itself") String assistant,
      @Schema(description = "Host that vouches for the assistant") String assistantHost,
      @Schema(description = "Host the buyer is sent to afterwards") String redirectHost,
      @Schema(description = "Whether that is a program on the buyer's own computer")
          boolean onThisComputer,
      @Schema(description = "What it wants to do: catalog.read, quotes.write")
          List<String> scopes) {
    static ConnectionRequestResponse from(Asked asked) {
      return new ConnectionRequestResponse(
          asked.assistant(),
          asked.clientHost(),
          asked.redirectHost(),
          asked.onThisComputer(),
          asked.scopes().stream().sorted().toList());
    }
  }

  record ConnectionDecisionRequest(@NotNull Boolean allow) {}

  record ConnectionDecisionResponse(
      @Schema(description = "Where to send the browser now: back to the assistant")
          String redirectTo) {}

  record ConnectionResponse(
      UUID id,
      String assistant,
      String assistantHost,
      List<String> scopes,
      Instant connectedAt,
      @Schema(
              nullable = true,
              description = "When it last called us (to the minute); null if it never did")
          @Nullable Instant lastUsedAt) {
    static ConnectionResponse from(Connection c) {
      return new ConnectionResponse(
          c.id(),
          c.assistant(),
          URI.create(c.clientId()).getHost(),
          c.scopes().stream().sorted().toList(),
          c.connectedAt(),
          c.lastUsedAt());
    }
  }

  record ConnectionPage(
      List<ConnectionResponse> items, int page, int size, long totalItems, int totalPages) {}
}
