package com.agentshelf.connect.internal.security;

import com.agentshelf.connect.internal.domain.RedirectAddress;
import com.agentshelf.connect.internal.domain.Scope;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2AuthorizationCodeRequestAuthenticationConverter;
import org.springframework.security.web.authentication.AuthenticationConverter;

/** What we check in an authorization request on top of Spring's own checks (ADR 0028). */
final class AuthorizeRequests {

  private static final int MAX_STATE = 2000;

  /**
   * How ChatGPT and others ask to stay connected. Every connection gets a refresh token anyway, so
   * it is accepted and then left out: it is not something a buyer allows on top.
   */
  static final String OFFLINE_ACCESS = "offline_access";

  private AuthorizeRequests() {}

  /** A client that names no scopes asks for all of them; the buyer still sees and decides. */
  static AuthenticationConverter converter() {
    AuthenticationConverter spring = new OAuth2AuthorizationCodeRequestAuthenticationConverter();
    return request -> {
      Authentication converted = spring.convert(request);
      if (converted instanceof OAuth2AuthorizationCodeRequestAuthenticationToken asked
          && (asked.getScopes().isEmpty() || asked.getScopes().contains(OFFLINE_ACCESS))) {
        Set<String> scopes = new HashSet<>(asked.getScopes());
        scopes.remove(OFFLINE_ACCESS);
        return new OAuth2AuthorizationCodeRequestAuthenticationToken(
            asked.getAuthorizationUri(),
            asked.getClientId(),
            (Authentication) asked.getPrincipal(),
            asked.getRedirectUri(),
            asked.getState(),
            scopes.isEmpty() ? Scope.all() : scopes,
            asked.getAdditionalParameters());
      }
      return converted;
    };
  }

  static Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> validator(String resource) {
    return context -> {
      OAuth2AuthorizationCodeRequestAuthenticationToken asked = context.getAuthentication();
      // Until the redirect address is known to be the client's, nothing is sent to it.
      if (!RedirectAddress.matches(
          context.getRegisteredClient().getRedirectUris(), asked.getRedirectUri())) {
        throw refused(OAuth2ErrorCodes.INVALID_REQUEST, OAuth2ParameterNames.REDIRECT_URI, null);
      }
      String state = asked.getState();
      if (state != null && state.length() > MAX_STATE) {
        throw refused(OAuth2ErrorCodes.INVALID_REQUEST, OAuth2ParameterNames.STATE, null);
      }
      if (asked.getAdditionalParameters().containsKey(OAuth2ParameterNames.REQUEST_URI)) {
        throw refused("request_uri_not_supported", OAuth2ParameterNames.REQUEST_URI, asked);
      }
      if (!Scope.all().containsAll(asked.getScopes())) {
        throw refused(OAuth2ErrorCodes.INVALID_SCOPE, OAuth2ParameterNames.SCOPE, asked);
      }
      if (!resource.equals(asked.getAdditionalParameters().get(HashedAuthorizations.RESOURCE))) {
        throw refused("invalid_target", HashedAuthorizations.RESOURCE, asked);
      }
    };
  }

  private static OAuth2AuthorizationCodeRequestAuthenticationException refused(
      String code,
      String parameter,
      @Nullable OAuth2AuthorizationCodeRequestAuthenticationToken asked) {
    return new OAuth2AuthorizationCodeRequestAuthenticationException(
        new OAuth2Error(code, "Check the parameter " + parameter + ".", null), asked);
  }
}
