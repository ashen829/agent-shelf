package com.agentshelf.connect.internal.application;

import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.InvalidClientException;
import com.agentshelf.connect.internal.persistence.ClientStore;
import com.agentshelf.connect.internal.persistence.ClientStore.StoredClient;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Finds assistants by their client ID, the address of a document on a host we trust (ADR 0028). A
 * document is kept for a day. If it can't be fetched again, the old one is used for up to 30 days,
 * so a short outage at the assistant's side doesn't cut its buyers off.
 */
@Service
public class Clients {

  static final Duration FRESH = Duration.ofDays(1);
  static final Duration USABLE = Duration.ofDays(30);
  private static final int MAX_ID = 500;

  private static final Logger log = LoggerFactory.getLogger(Clients.class);

  private final ClientDocuments documents;
  private final ClientStore store;
  private final Set<String> hosts;
  private final int fetchesPerIp;

  Clients(
      ClientDocuments documents,
      ClientStore store,
      @Value("${agentshelf.connect.client-hosts}") List<String> hosts,
      @Value("${agentshelf.connect.client-fetches-per-ip}") int fetchesPerIp) {
    this.documents = documents;
    this.store = store;
    this.hosts =
        hosts.stream()
            .map(host -> host.strip().toLowerCase(Locale.ROOT))
            .filter(host -> !host.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    this.fetchesPerIp = fetchesPerIp;
  }

  /** The client, or nothing if it is unknown or not allowed. */
  public Optional<Client> find(String clientId, String ip, Instant now) {
    if (!isAllowedAddress(clientId)) {
      return Optional.empty();
    }
    Optional<StoredClient> stored = store.find(clientId);
    if (stored.isPresent() && stored.get().fetchedAt().isAfter(now.minus(FRESH))) {
      return stored.map(StoredClient::client);
    }
    if (store.countFetch(ip, now) > fetchesPerIp) {
      return usable(stored, now);
    }
    try {
      Client client = documents.fetch(clientId);
      store.save(client, now);
      return Optional.of(client);
    } catch (InvalidClientException e) {
      log.warn("Refused the client document {}: {}", clientId, e.getMessage());
      return Optional.empty();
    } catch (IOException e) {
      log.warn("Could not fetch the client document {}", clientId, e);
      return usable(stored, now);
    }
  }

  private static Optional<Client> usable(Optional<StoredClient> stored, Instant now) {
    return stored
        .filter(client -> client.fetchedAt().isAfter(now.minus(USABLE)))
        .map(StoredClient::client);
  }

  /** Only HTTPS on a listed host, written in exactly one way. */
  private boolean isAllowedAddress(String clientId) {
    if (clientId.length() > MAX_ID) {
      return false;
    }
    try {
      URI uri = new URI(clientId);
      String path = uri.getRawPath();
      return "https".equals(uri.getScheme())
          && uri.getHost() != null
          && hosts.contains(uri.getHost())
          && uri.getPort() == -1
          && uri.getRawUserInfo() == null
          && uri.getRawQuery() == null
          && uri.getRawFragment() == null
          && path != null
          && path.length() > 1
          && uri.normalize().equals(uri);
    } catch (URISyntaxException e) {
      return false;
    }
  }
}
