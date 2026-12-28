package com.agentshelf.connect.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.persistence.ClientStore;
import com.agentshelf.connect.internal.persistence.ClientStore.StoredClient;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClientsTest {

  private static final String ID = "https://claude.ai/oauth/client";
  private static final Client CLIENT = new Client(ID, "Claude", List.of("https://claude.ai/cb"));
  private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

  private final ClientDocuments documents = mock(ClientDocuments.class);
  private final ClientStore store = mock(ClientStore.class);
  private final Clients clients =
      new Clients(documents, store, List.of(" Claude.ai ", "", "chatgpt.com"), 2);

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://claude.ai/oauth/client",
        "https://evil.example/oauth/client",
        "https://claude.ai.evil.example/oauth/client",
        "https://claude.ai@evil.example/oauth/client",
        "https://x@claude.ai/oauth/client",
        "https://claude.ai:8080/oauth/client",
        "https://claude.ai/oauth/client?x=1",
        "https://claude.ai/oauth/client#x",
        "https://claude.ai/a/../oauth/client",
        "https://claude.ai/",
        "https://claude.ai",
        "https://127.0.0.1/oauth/client",
        "file:///etc/passwd",
        "claude",
        "https://claude.ai/ a"
      })
  void neverFetchesAnotherAddress(String clientId) {
    assertThat(clients.find(clientId, "1.2.3.4", NOW)).isEmpty();
    verifyNoInteractions(documents, store);
  }

  @Test
  void oneNetworkAddressCantMakeUsFetchWithoutLimit() throws IOException {
    when(store.find(anyString())).thenReturn(Optional.empty());
    when(documents.fetch(ID)).thenReturn(CLIENT);
    when(store.countFetch(any(), any())).thenReturn(2, 3);

    assertThat(clients.find(ID, "1.2.3.4", NOW)).contains(CLIENT);
    assertThat(clients.find(ID, "1.2.3.4", NOW)).isEmpty();
  }

  @Test
  void aKnownClientStillWorksOverTheLimit() {
    when(store.find(ID))
        .thenReturn(Optional.of(new StoredClient(CLIENT, NOW.minus(Duration.ofDays(2)))));
    when(store.countFetch(any(), any())).thenReturn(3);

    assertThat(clients.find(ID, "1.2.3.4", NOW)).contains(CLIENT);
    verifyNoInteractions(documents);
  }
}
