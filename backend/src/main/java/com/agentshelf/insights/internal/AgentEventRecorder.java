package com.agentshelf.insights.internal;

import com.agentshelf.agentgateway.AgentToolCalled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Stores every agent tool call. Runs on its own small thread pool, off the call's thread, so
 * storing can never slow down or fail a tool call. If the queue is full or the database is down the
 * event is dropped and counted in the log: these rows are analytics, not records of money.
 */
@Component
class AgentEventRecorder {

  private static final Logger log = LoggerFactory.getLogger(AgentEventRecorder.class);

  private final AgentEventStore store;

  AgentEventRecorder(AgentEventStore store) {
    this.store = store;
  }

  @Async(InsightsConfig.EXECUTOR)
  @EventListener
  void on(AgentToolCalled call) {
    try {
      store.save(call);
    } catch (RuntimeException e) {
      log.warn("Could not store the event of an agent tool call", e);
    }
  }
}
