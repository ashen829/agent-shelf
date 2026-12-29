package com.agentshelf.connect.internal.web;

import com.agentshelf.connect.internal.persistence.ConnectionStore;
import com.agentshelf.connect.internal.security.ConsentDecisions;
import com.agentshelf.connect.internal.web.ConnectDtos.ConnectionDecisionRequest;
import com.agentshelf.connect.internal.web.ConnectDtos.ConnectionDecisionResponse;
import com.agentshelf.connect.internal.web.ConnectDtos.ConnectionPage;
import com.agentshelf.connect.internal.web.ConnectDtos.ConnectionRequestResponse;
import com.agentshelf.connect.internal.web.ConnectDtos.ConnectionResponse;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.shared.NotFoundException;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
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

@RestController
@RequestMapping(path = "/api/v1/buyer", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Connections", description = "AI assistants a buyer connected (ADR 0028)")
class ConnectController {

  private final ObjectProvider<ConsentDecisions> decisions;
  private final ConnectionStore connections;
  private final IdentityApi identity;

  ConnectController(
      ObjectProvider<ConsentDecisions> decisions,
      ConnectionStore connections,
      IdentityApi identity) {
    this.decisions = decisions;
    this.connections = connections;
    this.identity = identity;
  }

  @Operation(
      operationId = "getConnectionRequest",
      summary = "What an assistant asks for, to show before the buyer decides")
  @ApiResponse(responseCode = "200", description = "The request")
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Not a buyer",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "The request is unknown, answered or older than ten minutes",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/connection-requests/{state}")
  ConnectionRequestResponse request(@PathVariable String state) {
    return ConnectionRequestResponse.from(open().asked(identity.currentBuyer(), state));
  }

  @Operation(
      operationId = "decideConnectionRequest",
      summary = "Allow or refuse the assistant. Either way the buyer goes back to it.")
  @ApiResponse(responseCode = "200", description = "Decided")
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Not a buyer",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "The request is unknown, answered or older than ten minutes",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/connection-requests/{state}/decision")
  ConnectionDecisionResponse decide(
      @PathVariable String state, @Valid @RequestBody ConnectionDecisionRequest body) {
    return new ConnectionDecisionResponse(
        open().decide(identity.currentBuyer(), state, body.allow()));
  }

  @Operation(
      operationId = "listConnections",
      summary = "The buyer's connected assistants, newest first")
  @ApiResponse(responseCode = "200", description = "A page of connections")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid page or size",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Not a buyer",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/connections")
  ConnectionPage list(
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    UUID buyer = identity.currentBuyer().buyerId();
    Instant now = Instant.now();
    long total = connections.count(buyer, now);
    return new ConnectionPage(
        connections.list(buyer, page, size, now).stream().map(ConnectionResponse::from).toList(),
        page,
        size,
        total,
        (int) ((total + size - 1) / size));
  }

  @Operation(
      operationId = "endConnection",
      summary = "End a connection. The assistant can't use the account from then on.")
  @ApiResponse(responseCode = "204", description = "Ended")
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Not a buyer",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "404",
      description = "No such connection",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @DeleteMapping("/connections/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void end(@PathVariable UUID id) {
    if (!connections.end(identity.currentBuyer().buyerId(), id)) {
      throw new NotFoundException("Connection not found.");
    }
  }

  private ConsentDecisions open() {
    ConsentDecisions open = decisions.getIfAvailable();
    if (open == null) {
      throw new NotFoundException("The marketplace is not open yet.");
    }
    return open;
  }
}
