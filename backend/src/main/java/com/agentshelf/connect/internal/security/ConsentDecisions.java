package com.agentshelf.connect.internal.security;

import com.agentshelf.connect.internal.domain.RedirectAddress;
import com.agentshelf.identity.CurrentBuyer;
import com.agentshelf.shared.NotFoundException;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContext;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.stereotype.Component;

/**
 * What the consent page shows and what the buyer decides. The page's {@code state} belongs to one
 * buyer and works once, for ten minutes.
 */
@ConditionalOnProperty(name = "agentshelf.marketplace.enabled", havingValue = "true")
@Component
public class ConsentDecisions {

  static final String GONE =
      "This request is no longer valid. Go back to your assistant and connect again.";

  private static final OAuth2TokenType STATE = new OAuth2TokenType(OAuth2ParameterNames.STATE);

  /**
   * An assistant that wants to connect.
   *
   * @param clientHost where its description comes from: a host we trust
   * @param redirectHost where the buyer is sent afterwards
   * @param onThisComputer whether that is a program on the buyer's own computer
   */
  public record Asked(
      String assistant,
      String clientHost,
      String redirectHost,
      boolean onThisComputer,
      Set<String> scopes) {}

  private final ConnectClients clients;
  private final HashedAuthorizations authorizations;
  private final OAuth2AuthorizationConsentAuthenticationProvider spring;
  private final AuthorizeResponses responses;
  private final AuthorizationServerContext context;

  ConsentDecisions(
      ConnectClients clients, HashedAuthorizations authorizations, ConnectAddresses addresses) {
    this.clients = clients;
    this.authorizations = authorizations;
    this.spring =
        new OAuth2AuthorizationConsentAuthenticationProvider(
            clients, authorizations, new NothingRemembered());
    this.responses = new AuthorizeResponses(addresses.issuer());
    this.context = new FixedContext(addresses.issuer());
  }

  public Asked asked(CurrentBuyer buyer, String state) {
    OAuth2AuthorizationRequest request = HashedAuthorizations.request(find(buyer, state));
    RegisteredClient client = clients.findByClientId(request.getClientId());
    if (client == null) {
      throw new NotFoundException(GONE);
    }
    String redirect = Objects.requireNonNull(request.getRedirectUri());
    return new Asked(
        client.getClientName(),
        URI.create(client.getClientId()).getHost(),
        RedirectAddress.host(redirect),
        RedirectAddress.isThisComputer(redirect),
        request.getScopes());
  }

  /** Records the decision and returns the address to send the buyer to. */
  public String decide(CurrentBuyer buyer, String state, boolean allowed) {
    OAuth2AuthorizationRequest request = HashedAuthorizations.request(find(buyer, state));
    Authentication principal =
        UsernamePasswordAuthenticationToken.authenticated(
            buyer.buyerId().toString(), null, List.of());
    AuthorizationServerContextHolder.setContext(context);
    try {
      Authentication granted =
          spring.authenticate(
              new OAuth2AuthorizationConsentAuthenticationToken(
                  request.getAuthorizationUri(),
                  request.getClientId(),
                  principal,
                  state,
                  allowed ? request.getScopes() : Set.of(),
                  null));
      return responses.granted(
          (OAuth2AuthorizationCodeRequestAuthenticationToken) Objects.requireNonNull(granted));
    } catch (OAuth2AuthorizationCodeRequestAuthenticationException e) {
      String address =
          responses.refused(e.getError(), e.getAuthorizationCodeRequestAuthentication());
      if (address == null) {
        throw new NotFoundException(GONE);
      }
      return address;
    } catch (OAuth2AuthenticationException e) {
      // Decided in another window at the same moment.
      throw new NotFoundException(GONE);
    } finally {
      AuthorizationServerContextHolder.resetContext();
    }
  }

  private OAuth2Authorization find(CurrentBuyer buyer, String state) {
    OAuth2Authorization pending = authorizations.findByToken(state, STATE);
    if (pending == null || !pending.getPrincipalName().equals(buyer.buyerId().toString())) {
      throw new NotFoundException(GONE);
    }
    return pending;
  }

  private record FixedContext(String issuer) implements AuthorizationServerContext {
    @Override
    public String getIssuer() {
      return issuer;
    }

    @Override
    public AuthorizationServerSettings getAuthorizationServerSettings() {
      return AuthorizationServerSettings.builder().issuer(issuer).build();
    }
  }
}
