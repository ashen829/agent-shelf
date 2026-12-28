package com.agentshelf.connect.internal.security;

import com.agentshelf.connect.internal.application.Clients;
import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.Scope;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Shows Spring's authorization server our clients. All follow the same rules (ADR 0028). */
class ConnectClients implements RegisteredClientRepository {

  static final Duration CODE_VALID_FOR = Duration.ofMinutes(1);
  static final Duration ACCESS_VALID_FOR = Duration.ofHours(1);
  static final Duration REFRESH_VALID_FOR = Duration.ofDays(30);

  private final Clients clients;

  ConnectClients(Clients clients) {
    this.clients = clients;
  }

  @Override
  public @Nullable RegisteredClient findByClientId(String clientId) {
    return clients
        .find(clientId, callerAddress(), Instant.now())
        .map(ConnectClients::registered)
        .orElse(null);
  }

  @Override
  public @Nullable RegisteredClient findById(String id) {
    return findByClientId(id);
  }

  @Override
  public void save(RegisteredClient client) {
    throw new UnsupportedOperationException("Clients describe themselves; none are registered");
  }

  private static RegisteredClient registered(Client client) {
    return RegisteredClient.withId(client.id())
        .clientId(client.id())
        .clientName(client.name())
        .clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
        .redirectUris(uris -> uris.addAll(client.redirectUris()))
        .scopes(scopes -> scopes.addAll(Scope.all()))
        .clientSettings(
            ClientSettings.builder()
                .requireProofKey(true)
                .requireAuthorizationConsent(true)
                .build())
        .tokenSettings(
            TokenSettings.builder()
                .authorizationCodeTimeToLive(CODE_VALID_FOR)
                .accessTokenFormat(OAuth2TokenFormat.REFERENCE)
                .accessTokenTimeToLive(ACCESS_VALID_FOR)
                .refreshTokenTimeToLive(REFRESH_VALID_FOR)
                .reuseRefreshTokens(false)
                .build())
        .build();
  }

  private static String callerAddress() {
    return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request
        ? request.getRequest().getRemoteAddr()
        : "";
  }
}
