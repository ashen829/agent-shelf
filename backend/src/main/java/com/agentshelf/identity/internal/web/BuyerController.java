package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.IdentityApi;
import com.agentshelf.identity.internal.application.BuyerAccounts;
import com.agentshelf.identity.internal.application.PasswordResets;
import com.agentshelf.identity.internal.application.Terms;
import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.security.BuyerLoginService;
import com.agentshelf.identity.internal.security.BuyerSessionUser;
import com.agentshelf.identity.internal.security.SessionManager;
import com.agentshelf.identity.internal.web.BuyerDtos.BuyerProfileRequest;
import com.agentshelf.identity.internal.web.BuyerDtos.BuyerResponse;
import com.agentshelf.identity.internal.web.BuyerDtos.BuyerSignupRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.AcceptTermsRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.FinishSignupRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.ForgotPasswordRequest;
import com.agentshelf.identity.internal.web.PasswordDtos.NewPasswordRequest;
import com.agentshelf.shared.NotFoundException;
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
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/buyer", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Buyers", description = "Accounts of companies that buy in the marketplace (ADR 0028)")
class BuyerController {

  private final BuyerAccounts accounts;
  private final Terms terms;
  private final BuyerLoginService logins;
  private final PasswordResets resets;
  private final SessionManager sessions;
  private final IdentityApi identity;
  private final boolean marketplace;

  BuyerController(
      BuyerAccounts accounts,
      Terms terms,
      BuyerLoginService logins,
      PasswordResets resets,
      SessionManager sessions,
      IdentityApi identity,
      @Value("${agentshelf.marketplace.enabled:false}") boolean marketplace) {
    this.accounts = accounts;
    this.terms = terms;
    this.logins = logins;
    this.resets = resets;
    this.sessions = sessions;
    this.identity = identity;
    this.marketplace = marketplace;
  }

  /** Runs before every method here: while the marketplace is off, there are no buyers. */
  @ModelAttribute
  void requireMarketplace() {
    if (!marketplace) {
      throw new NotFoundException("The marketplace is not open yet.");
    }
  }

  @Operation(
      operationId = "signUpBuyer",
      summary = "Start a buyer's sign-up: we email a link to finish it",
      description = "Always answers 202, whether or not the email already has an account.")
  @ApiResponse(responseCode = "202", description = "Check your email")
  @ApiResponse(
      responseCode = "429",
      description = "Too many sign-ups from this network; see the Retry-After header",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/auth/signup")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void signUp(@Valid @RequestBody BuyerSignupRequest body, HttpServletRequest request) {
    accounts.requestSignup(body.profile(), body.email(), request.getRemoteAddr(), Instant.now());
  }

  @Operation(
      operationId = "verifyBuyerEmail",
      summary = "Finish a sign-up with the token from the emailed link and a password, and sign in")
  @ApiResponse(responseCode = "200", description = "Account created and signed in")
  @ApiResponse(
      responseCode = "422",
      description = "The link is invalid, used or expired, or the terms aren't accepted",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PostMapping("/auth/verify-email")
  BuyerResponse verify(
      @Valid @RequestBody FinishSignupRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    return signIn(
        accounts.verify(body.token(), body.password(), body.termsVersion(), Instant.now()),
        request,
        response);
  }

  @Operation(operationId = "logInBuyer", summary = "Sign in as a buyer")
  @ApiResponse(responseCode = "200", description = "Signed in")
  @ApiResponse(
      responseCode = "401",
      description = "Email or password is incorrect",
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
  @PostMapping("/auth/login")
  BuyerResponse logIn(
      @Valid @RequestBody LoginRequest body,
      HttpServletRequest request,
      HttpServletResponse response) {
    Buyer buyer =
        logins.authenticate(body.email(), body.password(), request.getRemoteAddr(), Instant.now());
    return signIn(buyer, request, response);
  }

  @Operation(
      operationId = "forgotBuyerPassword",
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
  @PostMapping("/auth/forgot-password")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void forgotPassword(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
    resets.request(AccountKind.BUYER, body.email(), request.getRemoteAddr(), Instant.now());
  }

  @Operation(
      operationId = "resetBuyerPassword",
      summary = "Choose a new password with the token from the emailed link",
      description = "Signs the account out everywhere and ends every connected assistant.")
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
  @PostMapping("/auth/reset-password")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void resetPassword(@Valid @RequestBody NewPasswordRequest body) {
    resets.reset(AccountKind.BUYER, body.token(), body.password(), Instant.now());
  }

  private BuyerResponse signIn(
      Buyer buyer, HttpServletRequest request, HttpServletResponse response) {
    sessions.signIn(BuyerSessionUser.of(buyer), request, response);
    return response(buyer);
  }

  private BuyerResponse response(Buyer buyer) {
    return BuyerResponse.from(buyer, terms.toAccept(AccountKind.BUYER, buyer.id()));
  }

  @Operation(operationId = "acceptBuyerTerms", summary = "Accept the current buyer terms")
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
      description = "Not a buyer",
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
  BuyerResponse acceptTerms(@Valid @RequestBody AcceptTermsRequest body) {
    UUID buyer = identity.currentBuyer().buyerId();
    terms.accept(AccountKind.BUYER, buyer, body.version(), Instant.now());
    return response(accounts.get(buyer));
  }

  @Operation(operationId = "getBuyer", summary = "The signed-in buyer")
  @ApiResponse(responseCode = "200", description = "The buyer")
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
  @GetMapping("/me")
  BuyerResponse me() {
    return response(accounts.get(identity.currentBuyer().buyerId()));
  }

  @Operation(operationId = "updateBuyer", summary = "Change the company, name or country")
  @ApiResponse(responseCode = "200", description = "Saved")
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
      responseCode = "409",
      description = "Changed since it was loaded",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(
      responseCode = "422",
      description = "A value that can't be used",
      content =
          @Content(
              mediaType = ProblemResponses.MEDIA_TYPE,
              schema = @Schema(implementation = ProblemDetail.class)))
  @PutMapping("/me")
  BuyerResponse update(@Valid @RequestBody BuyerProfileRequest body) {
    return response(
        accounts.edit(identity.currentBuyer().buyerId(), body.profile(), body.version()));
  }
}
