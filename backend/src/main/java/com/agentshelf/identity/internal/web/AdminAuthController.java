package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.internal.application.AdminAccounts;
import com.agentshelf.identity.internal.security.AdminLoginService;
import com.agentshelf.identity.internal.security.AdminSessionUser;
import com.agentshelf.identity.internal.security.SessionManager;
import com.agentshelf.identity.internal.web.AdminDtos.AcceptInviteRequest;
import com.agentshelf.identity.internal.web.AdminDtos.AdminCodeRequest;
import com.agentshelf.identity.internal.web.AdminDtos.AdminLoginStarted;
import com.agentshelf.identity.internal.web.AdminDtos.AdminMe;
import com.agentshelf.shared.ProblemResponses;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/admin/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Admin auth", description = "Signing in to the staff console (ADR 0029)")
class AdminAuthController {

  private final AdminLoginService logins;
  private final AdminAccounts accounts;
  private final SessionManager sessions;
  private final IdentityApi identity;

  AdminAuthController(
      AdminLoginService logins,
      AdminAccounts accounts,
      SessionManager sessions,
      IdentityApi identity) {
    this.logins = logins;
    this.accounts = accounts;
    this.sessions = sessions;
    this.identity = identity;
  }

  @Operation(
      operationId = "startAdminLogin",
      summary = "Step one: the password. A 6-digit code follows by email")
  @ApiResponse(responseCode = "200", description = "Use the token and the code in step two")
  @ApiResponse(
      responseCode = "401",
      description = "Email or password is incorrect",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "Too many failed attempts or codes; see the Retry-After header",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/login")
  AdminLoginStarted start(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
    return new AdminLoginStarted(
        logins.start(body.email(), body.password(), request.getRemoteAddr(), Instant.now()));
  }

  @Operation(operationId = "finishAdminLogin", summary = "Step two: the emailed code")
  @ApiResponse(responseCode = "200", description = "Signed in")
  @ApiResponse(
      responseCode = "401",
      description = "The code is wrong, used up or expired",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/code")
  AdminMe finish(
      @Valid @RequestBody AdminCodeRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    AdminSessionUser admin =
        logins.finish(body.token(), body.code(), request.getRemoteAddr(), Instant.now());
    sessions.signIn(admin, request, response);
    return new AdminMe(admin.adminId(), admin.email());
  }

  @Operation(
      operationId = "acceptAdminInvite",
      summary = "Choose a password with the link from the invitation")
  @ApiResponse(responseCode = "204", description = "Done: log in now")
  @ApiResponse(
      responseCode = "422",
      description = "The invitation is invalid, used or expired",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/accept-invite")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void accept(@Valid @RequestBody AcceptInviteRequest body) {
    accounts.accept(body.token(), body.password(), Instant.now());
  }

  @Operation(operationId = "adminMe", summary = "The signed-in admin")
  @ApiResponse(responseCode = "200", description = "The admin")
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/me")
  AdminMe me() {
    return AdminMe.from(identity.currentAdmin());
  }
}
