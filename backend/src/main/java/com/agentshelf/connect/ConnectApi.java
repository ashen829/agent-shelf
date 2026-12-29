package com.agentshelf.connect;

import com.agentshelf.connect.internal.domain.Scope;
import com.agentshelf.connect.internal.domain.Secrets;
import com.agentshelf.connect.internal.persistence.ConnectionStore;
import com.agentshelf.connect.internal.security.ConnectAddresses;
import com.agentshelf.identity.IdentityApi;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Public API of the connect module: who an access token belongs to. */
@Service
public class ConnectApi {

  /** Search and read products and prices. */
  public static final String CATALOG_READ = Scope.CATALOG_READ.value();

  /** Ask for quotes and see their status. */
  public static final String QUOTES_WRITE = Scope.QUOTES_WRITE.value();

  private final ConnectionStore connections;
  private final IdentityApi identity;
  private final ObjectProvider<ConnectAddresses> addresses;

  ConnectApi(
      ConnectionStore connections,
      IdentityApi identity,
      ObjectProvider<ConnectAddresses> addresses) {
    this.connections = connections;
    this.identity = identity;
    this.addresses = addresses;
  }

  /**
   * The {@code WWW-Authenticate} value that tells an assistant where to sign in and what to ask for
   * (RFC 9728, RFC 6750). While buyers can't connect it only names the scheme.
   *
   * @param error an RFC 6750 error code, or null when no token was sent
   */
  public String challenge(@Nullable String error) {
    ConnectAddresses ours = addresses.getIfAvailable();
    if (ours == null) {
      return "Bearer realm=\"agentshelf\"";
    }
    return "Bearer "
        + (error == null ? "" : "error=\"" + error + "\", ")
        + "resource_metadata=\""
        + ours.resourceMetadata()
        + "\", scope=\""
        + String.join(" ", Scope.all().stream().sorted().toList())
        + "\"";
  }

  /**
   * The buyer behind an access token. Read from the database on every call, so an ended connection
   * and a suspended buyer are refused at once.
   */
  @Transactional
  public Optional<ConnectedBuyer> authenticate(String accessToken) {
    if (addresses.getIfAvailable() == null) {
      // Switched off: tokens given out before stop working.
      return Optional.empty();
    }
    Instant now = Instant.now();
    return connections
        .findByAccessToken(Secrets.hash(accessToken), now)
        .flatMap(connection ->
            identity
                .activeBuyer(connection.buyerId())
                .map(buyer -> {
                  connections.touch(connection.id(), now);
                  return new ConnectedBuyer(
                      connection.id(), connection.assistant(), buyer, connection.scopes());
                }));
  }
}
