package com.agentshelf.connect.internal.client;

import com.agentshelf.connect.internal.application.ClientDocuments;
import com.agentshelf.connect.internal.domain.Client;
import com.agentshelf.connect.internal.domain.InvalidClientException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Fetches the document over HTTP: no redirects, at most 3 seconds and 20 KB. */
public class HttpClientDocuments implements ClientDocuments {

  static final int MAX_BYTES = 20 * 1024;

  private final JsonMapper json;
  private final Duration timeout;
  private final HttpClient http;

  public HttpClientDocuments(JsonMapper json) {
    this(json, Duration.ofSeconds(3));
  }

  HttpClientDocuments(JsonMapper json, Duration timeout) {
    this.json = json;
    this.timeout = timeout;
    this.http =
        HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(timeout)
            .build();
  }

  @Override
  public Client fetch(String clientId) throws IOException {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(clientId)).header("Accept", "application/json").build();
    HttpResponse<byte[]> response = send(request);
    int status = response.statusCode();
    if (status == 429 || status >= 500) {
      throw new IOException("status " + status);
    }
    if (status != 200) {
      throw new InvalidClientException("status " + status);
    }
    return read(clientId, response.body());
  }

  /** The time limit covers the whole answer, so a server can't hold us by sending it slowly. */
  private HttpResponse<byte[]> send(HttpRequest request) throws IOException {
    CompletableFuture<HttpResponse<byte[]>> answer =
        http.sendAsync(request, BodyHandlers.limiting(BodyHandlers.ofByteArray(), MAX_BYTES));
    try {
      return answer.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      answer.cancel(true);
      throw new IOException("timed out", e);
    } catch (ExecutionException e) {
      throw new IOException("failed", e.getCause());
    } catch (InterruptedException e) {
      answer.cancel(true);
      Thread.currentThread().interrupt();
      throw new IOException("interrupted", e);
    }
  }

  private Client read(String clientId, byte[] body) {
    JsonNode document;
    try {
      document = json.readTree(body);
    } catch (JacksonException e) {
      throw new InvalidClientException("not JSON");
    }
    if (!allowsNoSecret(document)) {
      throw new InvalidClientException("the client only signs in with a secret or a key");
    }
    List<String> redirects = new ArrayList<>();
    for (JsonNode address : document.path("redirect_uris")) {
      redirects.add(address.isString() ? address.stringValue() : "");
    }
    return Client.of(
        clientId, text(document, "client_id"), text(document, "client_name"), redirects);
  }

  /** Clients are public here: PKCE protects them, not a secret. */
  private static boolean allowsNoSecret(JsonNode document) {
    String method = text(document, "token_endpoint_auth_method");
    if (method == null || "none".equals(method)) {
      return true;
    }
    for (JsonNode supported : document.path("token_endpoint_auth_methods_supported")) {
      if (supported.isString() && "none".equals(supported.stringValue())) {
        return true;
      }
    }
    return false;
  }

  private static @Nullable String text(JsonNode document, String field) {
    JsonNode value = document.path(field);
    return value.isString() ? value.stringValue() : null;
  }
}
