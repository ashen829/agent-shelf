package com.agentshelf.connect.internal.client;

import com.agentshelf.connect.internal.application.ClientDocuments;
import com.agentshelf.connect.internal.domain.Client;
import java.util.List;

/** A made-up assistant for the end-to-end tests, which use no network. */
class E2eClientDocuments implements ClientDocuments {

  @Override
  public Client fetch(String clientId) {
    return Client.of(clientId, clientId, "Test Assistant", List.of("http://127.0.0.1/callback"));
  }
}
