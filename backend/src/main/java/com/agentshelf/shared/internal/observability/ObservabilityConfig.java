package com.agentshelf.shared.internal.observability;

import com.github.kagkarlsson.scheduler.event.ExecutionInterceptor;
import com.github.kagkarlsson.scheduler.task.CompletionHandler;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

@Configuration
class ObservabilityConfig {

  /** Health checks run every few seconds: they would drown the real requests. */
  @Bean
  ObservationPredicate withoutHealthChecks() {
    return (name, context) ->
        !(context instanceof ServerRequestObservationContext request)
            || !isHealthCheck(request.getCarrier());
  }

  private static boolean isHealthCheck(@Nullable HttpServletRequest request) {
    return request != null && request.getRequestURI().startsWith("/actuator");
  }

  /** Every background job is one observation: a timer per job and a trace of its own. */
  @Bean
  ExecutionInterceptor observedJobs(ObservationRegistry registry) {
    return (instance, context, chain) ->
        Observation.createNotStarted("agentshelf.job", registry)
            .lowCardinalityKeyValue("task", instance.getTaskName())
            .<CompletionHandler<?>>observe(() -> chain.proceed(instance, context));
  }
}
