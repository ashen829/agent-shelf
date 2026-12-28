package com.agentshelf.connect;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;

/** Plays the assistant's side of the OAuth flow, the way Claude and ChatGPT do. */
public final class OAuthTestClient {

  public static final String CLIENT = "https://claude.ai/oauth/test-client";
  public static final String REDIRECT = "https://claude.ai/api/mcp/auth_callback";
  public static final String ISSUER = "http://localhost:4200";
  public static final String RESOURCE = ISSUER + "/mcp";

  private static final HttpClient HTTP = HttpClient.newHttpClient();

  private final int port;
  private final String verifier = UUID.randomUUID() + "-" + UUID.randomUUID();

  public OAuthTestClient(int port) {
    this.port = port;
  }

  /** The parameters of a good request; tests change one. */
  public Map<String, String> parameters() {
    Map<String, String> parameters = new LinkedHashMap<>();
    parameters.put("response_type", "code");
    parameters.put("client_id", CLIENT);
    parameters.put("redirect_uri", REDIRECT);
    parameters.put("scope", "catalog.read quotes.write");
    parameters.put("state", "client state/+");
    parameters.put("code_challenge", challenge());
    parameters.put("code_challenge_method", "S256");
    parameters.put("resource", RESOURCE);
    return parameters;
  }

  public HttpResponse<String> authorize(BrowserClient browser, Map<String, String> parameters) {
    return browser.get("/oauth2/authorize?" + form(parameters));
  }

  /** Asks to connect; returns the state of the consent page. */
  public String ask(BrowserClient buyer) {
    return ask(buyer, parameters());
  }

  public String ask(BrowserClient buyer, Map<String, String> parameters) {
    String to = location(authorize(buyer, parameters));
    assertThat(to).startsWith(ISSUER + "/buyer/connect?");
    return param(to, "state");
  }

  public static HttpResponse<String> decide(BrowserClient buyer, String state, boolean allow) {
    return buyer.post(
        "/api/v1/buyer/connection-requests/" + state + "/decision", "{\"allow\": " + allow + "}");
  }

  /** Connects and returns the code. */
  public String code(BrowserClient buyer) {
    HttpResponse<String> decided = decide(buyer, ask(buyer), true);
    assertThat(decided.statusCode()).as(decided.body()).isEqualTo(200);
    return param(json(decided).path("redirectTo").asString(), "code");
  }

  public JsonNode connect(BrowserClient buyer) {
    HttpResponse<String> tokens = redeem(code(buyer));
    assertThat(tokens.statusCode()).as(tokens.body()).isEqualTo(200);
    return json(tokens);
  }

  public HttpResponse<String> redeem(String code) {
    return redeem(code, verifier, CLIENT, REDIRECT);
  }

  public HttpResponse<String> redeem(String code, String verifier, String client, String to) {
    return post(
        "/oauth2/token",
        Map.of(
            "grant_type", "authorization_code",
            "code", code,
            "redirect_uri", to,
            "client_id", client,
            "code_verifier", verifier,
            "resource", RESOURCE));
  }

  public HttpResponse<String> refresh(String token) {
    return post(
        "/oauth2/token",
        Map.of("grant_type", "refresh_token", "refresh_token", token, "client_id", CLIENT));
  }

  public HttpResponse<String> post(String path, Map<String, String> form) {
    return send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(form)))
            .build());
  }

  public HttpResponse<String> get(String path) {
    return send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build());
  }

  private static HttpResponse<String> send(HttpRequest request) {
    try {
      return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  public static String location(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(302);
    return response.headers().firstValue("Location").orElseThrow();
  }

  /** A query parameter that must be there. */
  public static String param(String address, String name) {
    return Objects.requireNonNull(query(address).get(name), address);
  }

  public static Map<String, String> query(String address) {
    return Arrays.stream(URI.create(address).getRawQuery().split("&"))
        .map(pair -> pair.split("=", 2))
        .collect(
            Collectors.toMap(
                pair -> pair[0], pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
  }

  private static String form(Map<String, String> values) {
    return values.entrySet().stream()
        .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
        .collect(Collectors.joining("&"));
  }

  private String challenge() {
    try {
      return Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(
              MessageDigest.getInstance("SHA-256")
                  .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
