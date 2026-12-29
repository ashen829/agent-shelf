package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.internal.application.AdminAccounts;
import com.agentshelf.identity.internal.web.AdminDtos.AdminLogPage;
import com.agentshelf.identity.internal.web.AdminDtos.AdminPage;
import com.agentshelf.identity.internal.web.AdminDtos.AdminResponse;
import com.agentshelf.identity.internal.web.AdminDtos.DisableAdminRequest;
import com.agentshelf.identity.internal.web.AdminDtos.InviteAdminRequest;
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
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/admin", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Admin", description = "Platform admins and what they did (ADR 0029)")
@ApiResponse(
    responseCode = "401",
    description = "Not signed in",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(
    responseCode = "403",
    description = "Not a platform admin",
    content =
        @Content(
            mediaType = ProblemResponses.MEDIA_TYPE,
            schema = @Schema(implementation = ProblemDetail.class)))
class AdminController {

  private final AdminAccounts accounts;
  private final IdentityApi identity;

  AdminController(AdminAccounts accounts, IdentityApi identity) {
    this.accounts = accounts;
    this.identity = identity;
  }

  @Operation(operationId = "listAdmins", summary = "One page of the platform admins, by email")
  @ApiResponse(responseCode = "200", description = "A page of admins")
  @GetMapping("/admins")
  AdminPage admins(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
    identity.currentAdmin();
    return AdminPage.from(accounts.page(page, size));
  }

  @Operation(operationId = "inviteAdmin", summary = "Invite an admin, or send a new invitation")
  @ApiResponse(responseCode = "201", description = "Invited by email")
  @ApiResponse(
      responseCode = "409",
      description = "Already an admin",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/admins")
  @ResponseStatus(HttpStatus.CREATED)
  AdminResponse invite(@Valid @RequestBody InviteAdminRequest body) {
    return AdminResponse.from(
        accounts.invite(identity.currentAdmin(), body.email(), Instant.now()));
  }

  @Operation(operationId = "disableAdmin", summary = "Turn an admin away from now on")
  @ApiResponse(responseCode = "204", description = "Disabled; open sessions stopped working")
  @ApiResponse(
      responseCode = "404",
      description = "No such admin",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "Yourself, or already disabled",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/admins/{id}/disable")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void disable(@PathVariable UUID id, @Valid @RequestBody DisableAdminRequest body) {
    accounts.disable(identity.currentAdmin(), id, body.reason().strip(), Instant.now());
  }

  @Operation(operationId = "listAdminActions", summary = "The admin log, newest first")
  @ApiResponse(responseCode = "200", description = "A page of the log")
  @GetMapping("/log")
  AdminLogPage log(
      @RequestParam(required = false) @Nullable UUID targetId,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
    identity.currentAdmin();
    return AdminLogPage.from(identity.adminActions(targetId, page, size));
  }
}
