package com.agentshelf.connect.internal.security;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/** The address the buyer is sent back to. It always says who answers ({@code iss}, RFC 9207). */
record AuthorizeResponses(String issuer) {

  String granted(OAuth2AuthorizationCodeRequestAuthenticationToken granted) {
    return with(granted)
        .queryParam(
            OAuth2ParameterNames.CODE,
            encode(Objects.requireNonNull(granted.getAuthorizationCode()).getTokenValue()))
        .build(true)
        .toUriString();
  }

  /** Null if there is no address we may send this error to. */
  @Nullable String refused(
      OAuth2Error error, @Nullable OAuth2AuthorizationCodeRequestAuthenticationToken asked) {
    if (asked == null || asked.getRedirectUri() == null) {
      return null;
    }
    UriComponentsBuilder address =
        with(asked).queryParam(OAuth2ParameterNames.ERROR, encode(error.getErrorCode()));
    if (error.getDescription() != null) {
      address.queryParam(OAuth2ParameterNames.ERROR_DESCRIPTION, encode(error.getDescription()));
    }
    return address.build(true).toUriString();
  }

  private UriComponentsBuilder with(OAuth2AuthorizationCodeRequestAuthenticationToken asked) {
    UriComponentsBuilder address =
        UriComponentsBuilder.fromUriString(Objects.requireNonNull(asked.getRedirectUri()))
            .queryParam("iss", encode(issuer));
    if (asked.getState() != null) {
      address.queryParam(OAuth2ParameterNames.STATE, encode(asked.getState()));
    }
    return address;
  }

  private static String encode(String value) {
    return UriUtils.encode(value, StandardCharsets.UTF_8);
  }
}
