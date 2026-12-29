package com.agentshelf.identity.internal.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Requests that carry a link's token or ask for a link, the same for suppliers and buyers. */
final class PasswordDtos {

  private PasswordDtos() {}

  /** The token from an emailed link and the password chosen on its page. */
  record NewPasswordRequest(
      @NotBlank @Size(max = 100) String token,
      @NotBlank @Size(min = 12, max = 64, message = "must be 12 to 64 characters") @MaxUtf8Bytes(72)
          String password) {}

  /** The last step of a sign-up. */
  record FinishSignupRequest(
      @NotBlank @Size(max = 100) String token,
      @NotBlank @Size(min = 12, max = 64, message = "must be 12 to 64 characters") @MaxUtf8Bytes(72)
          String password,
      @Schema(
              nullable = true,
              description =
                  "The version of the terms the person accepted (getSite); needed when one is set")
          @Size(max = 40)
          @Nullable String termsVersion) {}

  record AcceptTermsRequest(@NotBlank @Size(max = 40) String version) {}

  record ForgotPasswordRequest(@NotBlank @Email @Size(max = 254) String email) {}
}
