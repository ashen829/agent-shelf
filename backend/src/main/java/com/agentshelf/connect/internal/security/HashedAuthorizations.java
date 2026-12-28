package com.agentshelf.connect.internal.security;

import com.agentshelf.connect.internal.domain.Secrets;
import com.agentshelf.connect.internal.persistence.AuthorizationStore;
import com.agentshelf.connect.internal.persistence.AuthorizationStore.Hashed;
import com.agentshelf.connect.internal.persistence.AuthorizationStore.Progress;
import com.agentshelf.connect.internal.persistence.AuthorizationStore.Request;
import com.agentshelf.connect.internal.persistence.AuthorizationStore.Secret;
import com.agentshelf.connect.internal.persistence.AuthorizationStore.Stored;
import com.agentshelf.identity.IdentityApi;
import com.agentshelf.shared.Ids;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

/**
 * Gives Spring's authorization server its view of a stored connection. The database only has
 * hashes, so a loaded token's value is a stand-in ("stored:" and the hash) unless it is the one the
 * caller just showed. A stand-in can't be used as a token: whatever a caller sends is hashed first.
 */
class HashedAuthorizations implements OAuth2AuthorizationService {

  static final String RESOURCE = "resource";

  private static final Logger log = LoggerFactory.getLogger(HashedAuthorizations.class);
  private static final String VERSION = "agentshelf.version";
  private static final String STAND_IN = "stored:";
  private static final String NONE = STAND_IN + "none";

  private final AuthorizationStore store;
  private final RegisteredClientRepository clients;
  private final IdentityApi identity;
  private final String authorizeUrl;
  private final String resource;

  HashedAuthorizations(
      AuthorizationStore store,
      RegisteredClientRepository clients,
      IdentityApi identity,
      String authorizeUrl,
      String resource) {
    this.store = store;
    this.clients = clients;
    this.identity = identity;
    this.authorizeUrl = authorizeUrl;
    this.resource = resource;
  }

  @Override
  public void save(OAuth2Authorization authorization) {
    Instant now = Instant.now();
    AtomicLong version = authorization.getAttribute(VERSION);
    if (version == null) {
      create(authorization, now);
      return;
    }
    UUID id = UUID.fromString(authorization.getId());
    OAuth2Authorization.Token<OAuth2RefreshToken> refresh = authorization.getRefreshToken();
    if (refresh != null && refresh.isInvalidated()) {
      // Revoked, or its code was used twice: the whole connection is over.
      log.info("Connection {} ended: its tokens were revoked", id);
      store.remove(id);
      return;
    }
    if (!store.advance(id, version.get(), progress(authorization), now)) {
      throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
    }
    version.incrementAndGet();
  }

  private void create(OAuth2Authorization authorization, Instant now) {
    OAuth2AuthorizationRequest request = request(authorization);
    Map<String, Object> more = request.getAdditionalParameters();
    store.create(
        new Request(
            Ids.newId(),
            UUID.fromString(authorization.getPrincipalName()),
            request.getClientId(),
            Objects.requireNonNull(request.getRedirectUri()),
            request.getState(),
            (String) Objects.requireNonNull(more.get(PkceParameterNames.CODE_CHALLENGE)),
            request.getScopes()),
        Secrets.hash(Objects.requireNonNull(state(authorization))),
        now);
  }

  private static Progress progress(OAuth2Authorization authorization) {
    String state = state(authorization);
    OAuth2Authorization.Token<OAuth2AuthorizationCode> code =
        authorization.getToken(OAuth2AuthorizationCode.class);
    return new Progress(
        authorization.getAuthorizedScopes(),
        state == null ? null : hash(state),
        code == null ? null : hashed(code.getToken()),
        code != null && code.isInvalidated(),
        active(authorization.getAccessToken()),
        active(authorization.getRefreshToken()));
  }

  private static @Nullable Hashed active(
      OAuth2Authorization.@Nullable Token<? extends OAuth2Token> token) {
    return token == null || token.isInvalidated() ? null : hashed(token.getToken());
  }

  private static @Nullable Hashed hashed(OAuth2Token token) {
    return token.getTokenValue().equals(NONE)
        ? null
        : new Hashed(hash(token.getTokenValue()), Objects.requireNonNull(token.getExpiresAt()));
  }

  private static String hash(String value) {
    return value.startsWith(STAND_IN) ? value.substring(STAND_IN.length()) : Secrets.hash(value);
  }

  @Override
  public void remove(OAuth2Authorization authorization) {
    store.remove(UUID.fromString(authorization.getId()));
  }

  @Override
  public @Nullable OAuth2Authorization findById(String id) {
    throw new UnsupportedOperationException("Connections are found by their secrets only");
  }

  @Override
  public @Nullable OAuth2Authorization findByToken(
      String value, @Nullable OAuth2TokenType tokenType) {
    String hash = Secrets.hash(value);
    for (Secret secret : secrets(tokenType)) {
      Stored stored = store.find(secret, hash).orElse(null);
      if (stored != null) {
        return load(stored, secret, value);
      }
    }
    if (tokenType != null
        && OAuth2TokenType.REFRESH_TOKEN.equals(tokenType)
        && store.endIfReplaced(hash, Instant.now())) {
      log.warn("A connection was ended because a replaced refresh token was used again");
    }
    return null;
  }

  private static List<Secret> secrets(@Nullable OAuth2TokenType type) {
    if (type == null) {
      return List.of(Secret.REFRESH, Secret.ACCESS);
    }
    return switch (type.getValue()) {
      case OAuth2ParameterNames.STATE -> List.of(Secret.CONSENT);
      case OAuth2ParameterNames.CODE -> List.of(Secret.CODE);
      case OAuth2ParameterNames.ACCESS_TOKEN -> List.of(Secret.ACCESS);
      case OAuth2ParameterNames.REFRESH_TOKEN -> List.of(Secret.REFRESH);
      default -> List.of();
    };
  }

  private @Nullable OAuth2Authorization load(Stored stored, Secret by, String shown) {
    Request request = stored.request();
    Progress progress = stored.progress();
    RegisteredClient client = clients.findByClientId(request.clientId());
    if (client == null
        || (by == Secret.CONSENT && progress.consentHash() == null)
        || identity.activeBuyer(request.buyerId()).isEmpty()) {
      return null;
    }
    String buyer = request.buyerId().toString();
    OAuth2Authorization.Builder builder =
        OAuth2Authorization.withRegisteredClient(client)
            .id(request.id().toString())
            .principalName(buyer)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .authorizedScopes(progress.scopes())
            .attribute(VERSION, new AtomicLong(stored.version()))
            .attribute(
                Principal.class.getName(),
                UsernamePasswordAuthenticationToken.authenticated(buyer, null, List.of()))
            .attribute(OAuth2AuthorizationRequest.class.getName(), request(request));
    if (progress.consentHash() != null) {
      builder.attribute(
          OAuth2ParameterNames.STATE,
          by == Secret.CONSENT ? shown : STAND_IN + progress.consentHash());
    }
    Hashed code = progress.code();
    if (code != null) {
      builder.token(
          new OAuth2AuthorizationCode(
              value(code, by == Secret.CODE, shown),
              code.expiresAt().minus(ConnectClients.CODE_VALID_FOR),
              code.expiresAt()),
          metadata ->
              metadata.put(
                  OAuth2Authorization.Token.INVALIDATED_METADATA_NAME, progress.codeUsed()));
    }
    Hashed refresh = progress.refresh();
    if (refresh != null) {
      builder.refreshToken(
          new OAuth2RefreshToken(
              value(refresh, by == Secret.REFRESH, shown),
              refresh.expiresAt().minus(ConnectClients.REFRESH_VALID_FOR),
              refresh.expiresAt()));
      builder.accessToken(access(progress, by == Secret.ACCESS, shown));
    }
    return builder.build();
  }

  /** Refreshing needs an access token to be there, so a revoked one is loaded as long expired. */
  private static OAuth2AccessToken access(Progress progress, boolean isShown, String shown) {
    Hashed access = progress.access();
    String value = access == null ? NONE : value(access, isShown, shown);
    Instant expires = access == null ? Instant.EPOCH.plus(Duration.ofDays(1)) : access.expiresAt();
    return new OAuth2AccessToken(
        OAuth2AccessToken.TokenType.BEARER,
        value,
        expires.minus(ConnectClients.ACCESS_VALID_FOR),
        expires,
        progress.scopes());
  }

  private static String value(Hashed token, boolean isShown, String shown) {
    return isShown ? shown : STAND_IN + token.hash();
  }

  private OAuth2AuthorizationRequest request(Request request) {
    return OAuth2AuthorizationRequest.authorizationCode()
        .authorizationUri(authorizeUrl)
        .clientId(request.clientId())
        .redirectUri(request.redirectUri())
        .scopes(Set.copyOf(request.scopes()))
        .state(request.clientState())
        .additionalParameters(
            Map.of(
                PkceParameterNames.CODE_CHALLENGE,
                request.codeChallenge(),
                PkceParameterNames.CODE_CHALLENGE_METHOD,
                "S256",
                RESOURCE,
                resource))
        .build();
  }

  static OAuth2AuthorizationRequest request(OAuth2Authorization authorization) {
    return Objects.requireNonNull(
        authorization.<OAuth2AuthorizationRequest>getAttribute(
            OAuth2AuthorizationRequest.class.getName()));
  }

  private static @Nullable String state(OAuth2Authorization authorization) {
    return authorization.getAttribute(OAuth2ParameterNames.STATE);
  }
}
