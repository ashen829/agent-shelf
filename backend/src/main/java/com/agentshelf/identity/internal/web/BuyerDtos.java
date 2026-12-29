package com.agentshelf.identity.internal.web;

import com.agentshelf.identity.internal.application.Terms;
import com.agentshelf.identity.internal.domain.Buyer;
import com.agentshelf.identity.internal.domain.BuyerProfile;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Requests and responses of buyer accounts. */
final class BuyerDtos {

  private static final String LENGTH = "must be 2 to 100 characters";
  private static final String COUNTRY = "[A-Za-z]{2}";
  private static final String COUNTRY_MESSAGE = "must be a country code of two letters";

  private BuyerDtos() {}

  record BuyerSignupRequest(
      @NotBlank @Size(min = 2, max = 100, message = LENGTH) String companyName,
      @NotBlank @Size(min = 2, max = 100, message = LENGTH) String contactName,
      @Schema(description = "ISO 3166 code of two letters")
          @NotNull
          @Pattern(regexp = COUNTRY, message = COUNTRY_MESSAGE)
          String country,
      @NotBlank @Email @Size(max = 254) String email) {
    BuyerProfile profile() {
      return new BuyerProfile(companyName, contactName, country);
    }
  }

  record BuyerProfileRequest(
      @NotBlank @Size(min = 2, max = 100, message = LENGTH) String companyName,
      @NotBlank @Size(min = 2, max = 100, message = LENGTH) String contactName,
      @Schema(description = "ISO 3166 code of two letters")
          @NotNull
          @Pattern(regexp = COUNTRY, message = COUNTRY_MESSAGE)
          String country,
      @NotNull Long version) {
    BuyerProfile profile() {
      return new BuyerProfile(companyName, contactName, country);
    }
  }

  record BuyerResponse(
      UUID id,
      String companyName,
      String contactName,
      String country,
      String email,
      long version,
      @Schema(nullable = true, description = "Set while the current buyer terms aren't accepted")
          @Nullable TermsResponse termsToAccept) {
    static BuyerResponse from(Buyer buyer, Terms.@Nullable Text toAccept) {
      BuyerProfile p = buyer.profile();
      return new BuyerResponse(
          buyer.id(),
          p.companyName(),
          p.contactName(),
          p.country(),
          buyer.email(),
          buyer.version(),
          TermsResponse.from(toAccept));
    }
  }
}
