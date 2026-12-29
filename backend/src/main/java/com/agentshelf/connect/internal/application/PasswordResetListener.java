package com.agentshelf.connect.internal.application;

import com.agentshelf.connect.internal.persistence.ConnectionStore;
import com.agentshelf.identity.BuyerPasswordReset;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * A new password ends every assistant the buyer connected, in the same transaction: somebody who
 * knew the old one may have connected their own.
 */
@Component
class PasswordResetListener {

  private final ConnectionStore connections;

  PasswordResetListener(ConnectionStore connections) {
    this.connections = connections;
  }

  @EventListener
  void on(BuyerPasswordReset reset) {
    connections.endAll(reset.buyerId());
  }
}
