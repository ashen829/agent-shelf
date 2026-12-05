package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.agentgateway.internal.application.AgentKeyService;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/agent-keys", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Agent access", description = "API keys that let AI buying agents reach the catalog")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class AgentKeysController {

  private final AgentKeyService keys;
  private final IdentityApi identity;

  AgentKeysController(AgentKeyService keys, IdentityApi identity) {
    this.keys = keys;
    this.identity = identity;
  }

  @Operation(operationId = "listAgentKeys", summary = "The supplier's agent keys, newest first")
  @ApiResponse(responseCode = "200", description = "A page of keys, revoked ones included")
  @GetMapping
  AgentKeyPage list(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return AgentKeyPage.from(keys.list(user(), page, size));
  }

  @Operation(
      operationId = "createAgentKey",
      summary = "Create an agent key. The key is in the answer once and can't be shown again")
  @ApiResponse(responseCode = "201", description = "Created")
  @ApiResponse(
      responseCode = "422",
      description = "The name is not valid, or there are already too many active keys",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping
  ResponseEntity<CreatedAgentKeyResponse> create(@Valid @RequestBody CreateAgentKeyRequest body) {
    CreatedAgentKeyResponse created =
        CreatedAgentKeyResponse.from(keys.create(user(), body.name()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .cacheControl(CacheControl.noStore())
        .body(created);
  }

  @Operation(
      operationId = "revokeAgentKey",
      summary = "Revoke a key: agents using it are turned away from now on")
  @ApiResponse(responseCode = "200", description = "Revoked (or it already was)")
  @ApiResponse(
      responseCode = "404",
      description = "No such key for this supplier",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/{id}/revoke")
  AgentKeyResponse revoke(@PathVariable UUID id) {
    return AgentKeyResponse.from(keys.revoke(user(), id));
  }

  private CurrentUser user() {
    return identity.currentUser();
  }
}
