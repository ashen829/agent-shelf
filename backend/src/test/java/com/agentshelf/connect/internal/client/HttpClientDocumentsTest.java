package com.agentshelf.connect.internal.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.InvalidClientException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class HttpClientDocumentsTest {

  private HttpServer server;
  private ExecutorService threads;
  private String address;
  private final HttpClientDocuments documents =
      new HttpClientDocuments(JsonMapper.builder().build(), Duration.ofMillis(700));

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    threads = Executors.newCachedThreadPool();
    server.setExecutor(threads);
    server.start();
    address = "http://localhost:" + server.getAddress().getPort() + "/client.json";
  }

  @AfterEach
  void stop() {
    server.stop(0);
    threads.shutdownNow();
  }

  private void answer(int status, String body) {
    server.createContext(
        "/client.json",
        exchange -> {
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Location", "/elsewhere");
          exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
          try (var out = exchange.getResponseBody()) {
            out.write(bytes);
          }
        });
  }

  private String document(String more) {
    return """
    {"client_id": "%s", "client_name": "ChatGPT",
     "redirect_uris": ["https://chatgpt.com/connector_platform_oauth_redirect"]%s}
    """
        .formatted(address, more);
  }

  /** What chatgpt.com publishes: it prefers a key, and also works without one. */
  @Test
  void readsAClientThatAlsoWorksWithoutASecret() throws IOException {
    answer(
        200,
        document(
            """
            , "token_endpoint_auth_method": "private_key_jwt",
            "token_endpoint_auth_methods_supported": ["none", "private_key_jwt"]
            """));

    Client client = documents.fetch(address);

    assertThat(client.name()).isEqualTo("ChatGPT");
    assertThat(client.redirectUris())
        .containsExactly("https://chatgpt.com/connector_platform_oauth_redirect");
  }

  @Test
  void refusesAClientThatNeedsASecret() {
    answer(200, document(", \"token_endpoint_auth_method\": \"client_secret_basic\""));

    assertThatThrownBy(() -> documents.fetch(address)).isInstanceOf(InvalidClientException.class);
  }

  @ParameterizedTest
  @ValueSource(ints = {301, 302, 403, 404})
  void followsNoRedirectAndTakesNoOtherAnswer(int status) {
    answer(status, "");

    assertThatThrownBy(() -> documents.fetch(address)).isInstanceOf(InvalidClientException.class);
  }

  @ParameterizedTest
  @ValueSource(ints = {429, 500, 503})
  void aServerInTroubleCanBeAskedAgainLater(int status) {
    answer(status, "");

    assertThatThrownBy(() -> documents.fetch(address)).isInstanceOf(IOException.class);
  }

  @Test
  void refusesWhatIsNotADocument() {
    answer(200, "<html>");

    assertThatThrownBy(() -> documents.fetch(address)).isInstanceOf(InvalidClientException.class);
  }

  @Test
  void stopsReadingAfter20Kilobytes() {
    answer(200, document(", \"more\": \"" + "x".repeat(HttpClientDocuments.MAX_BYTES) + "\""));

    assertThatThrownBy(() -> documents.fetch(address)).isInstanceOf(IOException.class);
  }

  @Test
  void doesNotWaitForASlowAnswer() {
    server.createContext(
        "/client.json",
        exchange -> {
          exchange.sendResponseHeaders(200, 0);
          exchange.getResponseBody().write('{');
          exchange.getResponseBody().flush();
          sleep();
          exchange.close();
        });
    long started = System.nanoTime();

    assertThatThrownBy(() -> documents.fetch(address)).isInstanceOf(IOException.class);

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(3));
  }

  private static void sleep() {
    try {
      Thread.sleep(5000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
