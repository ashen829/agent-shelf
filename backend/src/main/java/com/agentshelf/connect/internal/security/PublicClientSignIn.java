package com.agentshelf.connect.internal.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.web.authentication.AuthenticationConverter;

/**
 * Lets clients without a secret refresh and revoke tokens by naming themselves. Spring only knows
 * them when they redeem a code. What proves the right here is the refresh token itself, which is
 * bound to the client and replaced at each use.
 */
final class PublicClientSignIn {

  private static final String MARK = "agentshelf.without-code";

  private PublicClientSignIn() {}

  /** Also refuses tokens for another resource than ours, whatever the grant. */
  static AuthenticationConverter converter(String resource) {
    return request -> {
      for (String asked : values(request, HashedAuthorizations.RESOURCE)) {
        if (!asked.equals(resource)) {
          throw new OAuth2AuthenticationException(new OAuth2Error("invalid_target"));
        }
      }
      return isRefresh(request) || isRevoke(request) ? client(request) : null;
    };
  }

  private static Authentication client(HttpServletRequest request) {
    String[] ids = values(request, OAuth2ParameterNames.CLIENT_ID);
    if (ids.length != 1) {
      throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_REQUEST);
    }
    return new OAuth2ClientAuthenticationToken(
        ids[0], ClientAuthenticationMethod.NONE, null, Map.of(MARK, true));
  }

  private static boolean isRefresh(HttpServletRequest request) {
    String[] grants = values(request, OAuth2ParameterNames.GRANT_TYPE);
    return grants.length == 1 && AuthorizationGrantType.REFRESH_TOKEN.getValue().equals(grants[0]);
  }

  private static boolean isRevoke(HttpServletRequest request) {
    return request.getRequestURI().equals(ConnectSecurityConfig.REVOKE);
  }

  private static String[] values(HttpServletRequest request, String name) {
    String[] values = request.getParameterValues(name);
    return values == null ? new String[0] : values;
  }

  static AuthenticationProvider provider(RegisteredClientRepository clients) {
    return new AuthenticationProvider() {
      @Override
      public @Nullable Authentication authenticate(Authentication authentication) {
        OAuth2ClientAuthenticationToken client = (OAuth2ClientAuthenticationToken) authentication;
        if (!client.getAdditionalParameters().containsKey(MARK)) {
          return null;
        }
        RegisteredClient known = clients.findByClientId(client.getName());
        if (known == null) {
          throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_CLIENT);
        }
        return new OAuth2ClientAuthenticationToken(known, ClientAuthenticationMethod.NONE, null);
      }

      @Override
      public boolean supports(Class<?> type) {
        return OAuth2ClientAuthenticationToken.class.isAssignableFrom(type);
      }
    };
  }
}
