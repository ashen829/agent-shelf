package com.agentshelf.agentgateway.internal.application;

import com.agentshelf.agentgateway.AgentToolCalled;
import com.agentshelf.agentgateway.AgentToolCalled.Outcome;
import java.time.Instant;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Tells a supplier's insights that somebody on the website opened a product or its price, like a
 * look by an assistant, without who it was.
 */
@Component
class MarketplaceLooks {

  private final ApplicationEventPublisher events;

  MarketplaceLooks(ApplicationEventPublisher events) {
    this.events = events;
  }

  <T> T count(String tool, Supplier<OfSupplier<T>> read) {
    long started = System.nanoTime();
    OfSupplier<T> answer = read.get();
    events.publishEvent(
        new AgentToolCalled(
            answer.supplierId(),
            AgentToolCalled.MARKETPLACE,
            "Marketplace buyers",
            tool,
            null,
            null,
            Map.of(),
            false,
            null,
            Outcome.OK,
            (System.nanoTime() - started) / 1_000_000,
            Instant.now()));
    return answer.body();
  }
}
