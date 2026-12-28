package com.agentshelf.connect;

import com.agentshelf.connect.internal.domain.Scope;
import com.agentshelf.connect.internal.domain.Secrets;
import com.agentshelf.connect.internal.persistence.ConnectionStore;
import com.agentshelf.identity.IdentityApi;
import java.time.Instant;
import java.util.Optional;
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

  ConnectApi(ConnectionStore connections, IdentityApi identity) {
    this.connections = connections;
    this.identity = identity;
  }

  /**
   * The buyer behind an access token. Read from the database on every call, so an ended connection
   * and a suspended buyer are refused at once.
   */
  @Transactional
  public Optional<ConnectedBuyer> authenticate(String accessToken) {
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
