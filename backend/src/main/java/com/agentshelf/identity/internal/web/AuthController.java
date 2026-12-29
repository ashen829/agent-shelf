package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.CurrentUser;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.internal.application.AccountQueries;
import com.agentshelf.identity.internal.application.PasswordResets;
import com.agentshelf.identity.internal.application.SignupCommand;
import com.agentshelf.identity.internal.application.SignupService;
import com.agentshelf.identity.internal.application.Terms;
import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.security.LoginService;
import com.agentshelf.identity.internal.security.SessionManager;
import com.agentshelf.identity.internal.security.SessionUser;
import com.agentshelf.identity.internal.web.PasswordDtos.AcceptTermsRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.FinishSignupRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.ForgotPasswordRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.NewPasswordRequest;
import com.agentshelf.shared.CurrencyCode;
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
@RequestMapping(path = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Auth", description = "Supplier sign-up, login and the current account")
class AuthController {

  private final SignupService signupService;
  private final LoginService loginService;
  private final PasswordResets resets;
  private final SessionManager sessions;
  private final AccountQueries accounts;
  private final Terms terms;
  private final IdentityApi identity;

  AuthController(
      SignupService signupService,
      LoginService loginService,
      PasswordResets resets,
      SessionManager sessions,
      AccountQueries accounts,
      Terms terms,
      IdentityApi identity) {
    this.signupService = signupService;
    this.loginService = loginService;
    this.resets = resets;
    this.sessions = sessions;
    this.accounts = accounts;
    this.terms = terms;
    this.identity = identity;
  }

  @Operation(
      operationId = "signup",
      summary = "Start a sign-up: we email a link to finish it",
      description =
          "Always answers 202, whether or not the email already has an account, so the form never"
              + " reveals who is registered. The account is created when the emailed link is opened"
              + " (verifyEmail).")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "Too many sign-ups from this network; see the Retry-After header",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "202", description = "Accepted: check your email")
  @PostMapping("/signup")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void signup(@Valid @RequestBody SignupRequest body, HttpServletRequest request) {
    signupService.requestSignup(
        new SignupCommand(body.companyName(), new CurrencyCode(body.currency()), body.email()),
        request.getRemoteAddr(),
        Instant.now());
  }

  @Operation(
      operationId = "verifyEmail",
      summary = "Finish a sign-up with the token from the emailed link and a password, and sign in")
  @ApiResponse(responseCode = "200", description = "Account created and signed in")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The link is invalid, used or expired, or the terms aren't accepted",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/verify-email")
  AccountResponse verifyEmail(
      @Valid @RequestBody FinishSignupRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    SessionUser user =
        signupService.verify(body.token(), body.password(), body.termsVersion(), Instant.now());
    sessions.signIn(user, request, response);
    return AccountResponse.from(accounts.account(toCurrentUser(user)));
  }

  @Operation(operationId = "login", summary = "Sign in with email and password")
  @ApiResponse(responseCode = "200", description = "Signed in")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Email or password is incorrect",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "Too many failed attempts; see the Retry-After header",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/login")
  AccountResponse login(
      @Valid @RequestBody LoginRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    SessionUser user =
        loginService.authenticate(body.email(), body.password(), request.getRemoteAddr());
    sessions.signIn(user, request, response);
    return AccountResponse.from(accounts.account(toCurrentUser(user)));
  }

  @Operation(
      operationId = "forgotPassword",
      summary = "Email a link to choose a new password",
      description = "Always answers 202, whether or not the email has an account.")
  @ApiResponse(responseCode = "202", description = "Accepted: check your email")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "429",
      description = "Too many attempts from this network; see the Retry-After header",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/forgot-password")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void forgotPassword(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
    resets.request(AccountKind.SUPPLIER, body.email(), request.getRemoteAddr(), Instant.now());
  }

  @Operation(
      operationId = "resetPassword",
      summary = "Choose a new password with the token from the emailed link",
      description = "Signs the account out everywhere.")
  @ApiResponse(responseCode = "204", description = "Saved: log in with the new password")
  @ApiResponse(
      responseCode = "400",
      description = "Invalid fields",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The link is invalid, used or expired",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/reset-password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void resetPassword(@Valid @RequestBody NewPasswordRequest body) {
    resets.reset(AccountKind.SUPPLIER, body.token(), body.password(), Instant.now());
  }

  @Operation(operationId = "logout", summary = "Sign out and end the session")
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "204", description = "Signed out (also when not signed in)")
  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void logout(HttpServletRequest request, HttpServletResponse response) {
    sessions.signOut(request, response);
  }

  @Operation(operationId = "me", summary = "The signed-in user and their supplier")
  @ApiResponse(responseCode = "200", description = "The current account")
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @GetMapping("/me")
  AccountResponse me() {
    return AccountResponse.from(accounts.account(identity.currentUser()));
  }

  @Operation(operationId = "acceptTerms", summary = "Accept the current supplier agreement")
  @ApiResponse(responseCode = "200", description = "Accepted")
  @ApiResponse(
      responseCode = "401",
      description = "Not signed in",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "403",
      description = "Missing or invalid CSRF token",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "The terms changed since they were shown",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/accept-terms")
  AccountResponse acceptTerms(@Valid @RequestBody AcceptTermsRequest body) {
    CurrentUser user = identity.currentUser();
    terms.accept(AccountKind.SUPPLIER, user.userId(), body.version(), Instant.now());
    return AccountResponse.from(accounts.account(user));
  }

  private static CurrentUser toCurrentUser(SessionUser user) {
    return new CurrentUser(user.userId(), user.supplierId(), user.role());
  }
}
