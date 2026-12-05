package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.shared.Money;

/** A price as text, so no agent loses precision to floating point. */
public record PriceText(String amount, String currency) {

  static PriceText of(Money money) {
    return new PriceText(money.toPlainString(), money.currency().value());
  }
}
