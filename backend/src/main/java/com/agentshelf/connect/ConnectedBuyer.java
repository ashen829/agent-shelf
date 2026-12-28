package com.agentshelf.connect;

import com.agentshelf.identity.CurrentBuyer;
import java.util.Set;
import java.util.UUID;

/**
 * A buyer whose assistant is calling with a valid access token.
 *
 * @param assistant the name the assistant gives itself
 * @param scopes what the buyer allowed, see {@link ConnectApi}
 */
public record ConnectedBuyer(
    UUID connectionId, String assistant, CurrentBuyer buyer, Set<String> scopes) {

  public ConnectedBuyer {
    scopes = Set.copyOf(scopes);
  }
}
