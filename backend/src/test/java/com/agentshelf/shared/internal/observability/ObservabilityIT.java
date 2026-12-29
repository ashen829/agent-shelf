package com.agentshelf.shared.internal.observability;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/** What is traced and measured (ADR 0026), seen where a collector would receive it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMetrics
@AutoConfigureTracing
@Import({TestcontainersConfiguration.class, ObservabilityIT.Spans.class})
class ObservabilityIT {

  @LocalServerPort private int port;
  @Autowired private Spans spans;
  @Autowired private MeterRegistry meters;

  @TestConfiguration
  static class Spans implements SpanExporter {

    private final List<SpanData> finished = new CopyOnWriteArrayList<>();

    @Bean
    SpanProcessor recordSpans() {
      return SimpleSpanProcessor.create(this);
    }

    @Override
    public CompletableResultCode export(Collection<SpanData> batch) {
      finished.addAll(batch);
      return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode flush() {
      return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode shutdown() {
      return CompletableResultCode.ofSuccess();
    }

    private List<SpanData> named(String part) {
      return finished.stream().filter(s -> s.getName().contains(part)).toList();
    }
  }

  private void get(String path, String traceparent) throws IOException, InterruptedException {
    try (HttpClient http = HttpClient.newHttpClient()) {
      http.send(
          HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
              .header("traceparent", traceparent)
              .build(),
          HttpResponse.BodyHandlers.discarding());
    }
  }

  @Test
  void aRequestIsTracedAndTimedByItsRouteNotItsId() {
    BrowserClient supplier = signedInSupplier(port, "LKR");

    supplier.get("/api/v1/products/0193a0b4-0000-7000-8000-0000000000ff");

    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(() -> assertThat(spans.named("/api/v1/products/{id}")).isNotEmpty());
    assertThat(
            meters
                .get("http.server.requests")
                .tags("uri", "/api/v1/products/{id}", "status", "404")
                .timer()
                .count())
        .isPositive();
  }

  @Test
  void aCallerCanNeitherChooseTheTraceIdNorSwitchTracingOff() throws Exception {
    String chosen = "4bf92f3577b34da6a3ce929d0e0e4736";

    // The last two digits say "do not record this".
    get("/api/v1/category-templates", "00-" + chosen + "-00f067aa0ba902b7-00");

    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(() -> assertThat(spans.named("http get")).isNotEmpty());
    assertThat(spans.finished).extracting(SpanData::getTraceId).doesNotContain(chosen);
    assertThat(spans.finished).extracting(s -> s.getSpanContext().isSampled()).containsOnly(true);
  }

  @Test
  void healthChecksAreNotTraced() throws Exception {
    get("/actuator/health", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01");

    // A later request is traced, so the health check would have been too by now.
    get("/api/v1/auth/me", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01");
    await()
        .atMost(Duration.ofSeconds(5))
        .untilAsserted(() -> assertThat(spans.named("http get")).isNotEmpty());
    assertThat(spans.named("actuator")).isEmpty();
    assertThat(
            meters.find("http.server.requests").timers().stream()
                .map(t -> t.getId().getTag("uri"))
                .filter(uri -> uri != null && uri.contains("actuator")))
        .isEmpty();
  }

  @Test
  void aBackgroundJobIsTracedAndTimed() {
    // This one runs by itself when the application starts.
    await()
        .atMost(Duration.ofSeconds(15))
        .untilAsserted(() ->
            assertThat(
                    meters
                        .find("agentshelf.job")
                        .tag("task", "identity-purge-login-attempts")
                        .timer())
                .isNotNull());
    assertThat(spans.named("agentshelf.job")).isNotEmpty();
  }
}
