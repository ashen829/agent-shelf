package com.agentshelf.connect.internal.security;

import com.agentshelf.connect.internal.application.Clients;
import com.agentshelf.connect.internal.domain.Scope;
import com.agentshelf.connect.internal.domain.Secrets;
import com.agentshelf.connect.internal.persistence.AuthorizationStore;
import com.agentshelf.identity.IdentityApi;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

/**
 * The OAuth authorization server for assistants (ADR 0028), only while the marketplace is open. It
 * answers on the few addresses listed here; Spring's other endpoints are not reachable. Runs before
 * the dashboard's chain and shares its session, so the buyer signs in on our own page.
 */
@ConditionalOnProperty(name = "agentshelf.marketplace.enabled", havingValue = "true")
@Configuration(proxyBeanMethods = false)
class ConnectSecurityConfig {

  static final String AUTHORIZE = "/oauth2/authorize";
  static final String TOKEN = "/oauth2/token";
  static final String REVOKE = "/oauth2/revoke";
  static final String SERVER_METADATA = "/.well-known/oauth-authorization-server";
  static final String RESOURCE_METADATA = "/.well-known/oauth-protected-resource";

  @Bean
  ConnectAddresses connectAddresses(@Value("${agentshelf.app-url}") String appUrl) {
    return ConnectAddresses.of(appUrl);
  }

  @Bean
  ConnectClients connectClients(Clients clients) {
    return new ConnectClients(clients);
  }

  @Bean
  HashedAuthorizations hashedAuthorizations(
      AuthorizationStore store,
      ConnectClients clients,
      IdentityApi identity,
      ConnectAddresses addresses) {
    return new HashedAuthorizations(
        store, clients, identity, addresses.issuer() + AUTHORIZE, addresses.resource());
  }

  @Bean
  @Order(2)
  SecurityFilterChain connectSecurityFilterChain(
      HttpSecurity http,
      ConnectClients clients,
      HashedAuthorizations authorizations,
      ConnectAddresses addresses)
      throws Exception {
    AuthorizeResponses responses = new AuthorizeResponses(addresses.issuer());
    PathPatternRequestMatcher.Builder path = PathPatternRequestMatcher.withDefaults();
    http.with(
        new OAuth2AuthorizationServerConfigurer(),
        server ->
            server
                .registeredClientRepository(clients)
                .authorizationService(authorizations)
                .authorizationConsentService(new NothingRemembered())
                .authorizationServerSettings(
                    AuthorizationServerSettings.builder().issuer(addresses.issuer()).build())
                .tokenGenerator(tokens())
                .clientAuthentication(client ->
                    client
                        .authenticationConverter(PublicClientSignIn.converter(addresses.resource()))
                        .authenticationProvider(PublicClientSignIn.provider(clients)))
                .authorizationEndpoint(endpoint ->
                    endpoint
                        .authorizationRequestConverters(converters -> {
                          converters.clear();
                          converters.add(AuthorizeRequests.converter());
                        })
                        .authorizationCodeRequestAuthenticationValidator(
                            AuthorizeRequests.validator(addresses.resource()))
                        .consentPage(addresses.issuer() + "/buyer/connect")
                        .errorResponseHandler((request, response, error) ->
                            refuse(response, error, responses, addresses)))
                .authorizationServerMetadataEndpoint(metadata ->
                    metadata.authorizationServerMetadataCustomizer(
                        builder -> builder.claims(ConnectSecurityConfig::describe))));
    return http.securityMatcher(
            new OrRequestMatcher(
                path.matcher(HttpMethod.GET, AUTHORIZE),
                path.matcher(HttpMethod.POST, TOKEN),
                path.matcher(HttpMethod.POST, REVOKE),
                path.matcher(HttpMethod.GET, SERVER_METADATA),
                path.matcher(HttpMethod.GET, RESOURCE_METADATA),
                path.matcher(HttpMethod.GET, RESOURCE_METADATA + "/mcp")))
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers(RESOURCE_METADATA, RESOURCE_METADATA + "/mcp")
                .permitAll()
                .requestMatchers(AUTHORIZE)
                .hasRole("BUYER")
                // Tokens are for the assistant itself; the endpoints check that it is a client.
                .anyRequest()
                .authenticated())
        // Nothing here changes data on the strength of a cookie: the decision goes through the API.
        .csrf(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .exceptionHandling(exceptions ->
            exceptions
                .authenticationEntryPoint(
                    (request, response, e) -> logIn(request, response, addresses))
                .accessDeniedHandler((request, response, e) -> logIn(request, response, addresses)))
        .headers(headers ->
            headers.contentSecurityPolicy(
                csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")))
        .build();
  }

  /** Random tokens. Spring gives clients without a secret no refresh token, so ours does. */
  private static OAuth2TokenGenerator<?> tokens() {
    return new DelegatingOAuth2TokenGenerator(
        new OAuth2AccessTokenGenerator(), ConnectSecurityConfig::refreshToken);
  }

  private static @Nullable OAuth2RefreshToken refreshToken(OAuth2TokenContext context) {
    if (!OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())) {
      return null;
    }
    Instant now = Instant.now();
    return new OAuth2RefreshToken(
        Secrets.newToken(), now, now.plus(ConnectClients.REFRESH_VALID_FOR));
  }

  /** The buyer signs in on our page, which then continues with the same request. */
  private static void logIn(
      HttpServletRequest request, HttpServletResponse response, ConnectAddresses addresses)
      throws IOException {
    if (!request.getRequestURI().equals(AUTHORIZE)) {
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      return;
    }
    String back = AUTHORIZE + "?" + request.getQueryString();
    response.sendRedirect(
        addresses.issuer()
            + "/buyer/login?returnUrl="
            + URLEncoder.encode(back, StandardCharsets.UTF_8));
  }

  /** Back to the client if we know its address, otherwise to a page that says what happened. */
  private static void refuse(
      HttpServletResponse response,
      AuthenticationException exception,
      AuthorizeResponses responses,
      ConnectAddresses addresses)
      throws IOException {
    String client =
        exception instanceof OAuth2AuthorizationCodeRequestAuthenticationException refused
            ? responses.refused(
                refused.getError(), refused.getAuthorizationCodeRequestAuthentication())
            : null;
    response.sendRedirect(client == null ? addresses.issuer() + "/buyer/connect" : client);
  }

  /** Says what this server really does: Spring's defaults name endpoints that are closed here. */
  private static void describe(Map<String, Object> claims) {
    claims
        .keySet()
        .removeAll(
            List.of(
                "jwks_uri",
                "introspection_endpoint",
                "introspection_endpoint_auth_methods_supported",
                "tls_client_certificate_bound_access_tokens",
                "dpop_signing_alg_values_supported"));
    claims.put("grant_types_supported", List.of("authorization_code", "refresh_token"));
    claims.put("token_endpoint_auth_methods_supported", List.of("none"));
    claims.put("revocation_endpoint_auth_methods_supported", List.of("none"));
    claims.put("code_challenge_methods_supported", List.of("S256"));
    claims.put(
        "scopes_supported",
        Stream.concat(Scope.all().stream(), Stream.of(AuthorizeRequests.OFFLINE_ACCESS))
            .sorted()
            .toList());
    claims.put("client_id_metadata_document_supported", true);
    claims.put("authorization_response_iss_parameter_supported", true);
  }
}
