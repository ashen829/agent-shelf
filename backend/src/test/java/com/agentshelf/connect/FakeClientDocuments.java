package com.agentshelf.connect;

import com.agentshelf.connect.internal.application.ClientDocuments;
import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.InvalidClientException;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Client documents without the network. Unknown addresses have none. */
public class FakeClientDocuments implements ClientDocuments {

  public final AtomicInteger fetches = new AtomicInteger();
  public final AtomicBoolean offline = new AtomicBoolean();

  @Override
  public Client fetch(String clientId) throws IOException {
    fetches.incrementAndGet();
    if (offline.get()) {
      throw new IOException("offline");
    }
    if (clientId.startsWith(OAuthTestClient.CLIENT)) {
      return Client.of(clientId, clientId, "Test Claude", List.of(OAuthTestClient.REDIRECT));
    }
    if (clientId.equals("https://claude.ai/oauth/on-this-computer")) {
      return Client.of(clientId, clientId, "Claude Code", List.of("http://localhost/callback"));
    }
    throw new InvalidClientException("status 404");
  }
}
