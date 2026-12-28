package com.agentshelf.connect.internal.application;

import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.InvalidClientException;
import java.io.IOException;

/** Reads a client's metadata document from the address that is the client's ID. */
public interface ClientDocuments {

  /**
   * @throws IOException if the document can't be read now
   * @throws InvalidClientException if there is none, or it can't be used
   */
  Client fetch(String clientId) throws IOException;
}
