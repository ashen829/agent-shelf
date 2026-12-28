package com.agentshelf.marketplace.internal.web;

import static com.agentshelf.AdminTestSupport.signedInAdmin;
import static com.agentshelf.MarketplaceTestSupport.add;
import static com.agentshelf.MarketplaceTestSupport.list;
import static com.agentshelf.MarketplaceTestSupport.status;
import static com.agentshelf.agentgateway.McpTestSupport.call;
import static com.agentshelf.agentgateway.McpTestSupport.client;
import static com.agentshelf.agentgateway.McpTestSupport.text;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.BuyerTestSupport;
import com.agentshelf.MarketplaceTestSupport.Shown;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.connect.FakeClientDocuments;
import com.agentshelf.connect.OAuthTestClient;
import com.agentshelf.identity.internal.application.AdminAccounts;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** A buyer's assistant reports a supplier; only staff read it, and nothing happens on its own. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "agentshelf.marketplace.enabled=true",
      "agentshelf.signup.max-per-ip=1000",
      "agentshelf.connect.client-fetches-per-ip=1000"
    })
@Import({TestcontainersConfiguration.class, ReportsIT.Documents.class})
class ReportsIT {

  private static final String REPORTS = "/api/v1/admin/reports";

  @TestConfiguration(proxyBeanMethods = false)
  static class Documents {
    @Bean
    @Primary
    FakeClientDocuments fakeClientDocuments() {
      return new FakeClientDocuments();
    }
  }

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private AdminAccounts accounts;

  private final String company = "Pipes " + UUID.randomUUID();
  private BrowserClient supplier;
  private UUID supplierId;
  private String pipe;
  private BrowserClient buyer;
  private McpSyncClient assistant;

  @BeforeEach
  void aSupplierAndABuyer() {
    supplier = signedInSupplier(port, "LKR");
    supplierId = list(jdbc, supplier, company, Shown.ALL);
    pipe = product("PIPE");
    buyer = BuyerTestSupport.signedInBuyer(port, "Hotel Blue");
    assistant =
        client(port, new OAuthTestClient(port).connect(buyer).path("access_token").asString());
  }

  @AfterEach
  void close() {
    assistant.close();
  }

  private String product(String sku) {
    return add(
        supplier,
        """
        {"sku": "%s", "name": "Item %s", "category": "Goods", "unit": "m", "price": "5",
         "stockQty": 1}
        """
            .formatted(sku, sku));
  }

  private CallToolResult report(Object... arguments) {
    return call(assistant, "report_listing", arguments);
  }

  private static void assertRefused(CallToolResult result, String message) {
    assertThat(result.isError()).as(text(result)).isEqualTo(Boolean.TRUE);
    assertThat(text(result)).contains(message);
  }

  private static void assertReceived(CallToolResult result) {
    assertThat(result.isError()).as(text(result)).isNotEqualTo(Boolean.TRUE);
    assertThat(text(result)).contains("Our staff will look at it");
  }

  /** This test's reports: the database is shared. */
  private List<JsonNode> ours(BrowserClient admin, boolean closed) {
    JsonNode first = json(admin.get(REPORTS + "?size=100&closed=" + closed));
    int last = Math.max(0, first.path("totalPages").asInt() - 1);
    return java.util.stream.IntStream.rangeClosed(0, last)
        .mapToObj(p -> json(admin.get(REPORTS + "?size=100&closed=" + closed + "&page=" + p)))
        .flatMap(p -> p.path("items").valueStream())
        .filter(r -> r.path("supplierName").asString().equals(company))
        .toList();
  }

  private int stored() {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM marketplace.report WHERE supplier_id = ?",
            Integer.class,
            supplierId);
    return count == null ? 0 : count;
  }

  @Test
  void staffReadAReportAndCloseIt() {
    BrowserClient admin = signedInAdmin(port, accounts);
    assertReceived(
        report("productId", pipe, "reason", "wrong_information", "details", "Not <b>PVC</b>."));

    JsonNode open = ours(admin, false).getFirst();
    assertThat(open.path("productName").asString()).isEqualTo("Item PIPE");
    assertThat(open.path("reason").asString()).isEqualTo("WRONG_INFORMATION");
    assertThat(open.path("details").asString()).isEqualTo("Not <b>PVC</b>.");
    assertThat(open.path("buyerCompany").asString()).isEqualTo("Hotel Blue");
    assertThat(open.path("closedAt").isNull()).isTrue();
    String url = REPORTS + "/" + open.path("id").asString() + "/close";

    assertThat(admin.post(url, "{\"version\": 0, \"note\": \" \"}").statusCode()).isEqualTo(400);
    assertThat(admin.post(url, "{\"version\": 7, \"note\": \"Ok\"}").statusCode()).isEqualTo(409);
    HttpResponse<String> closed =
        admin.post(url, "{\"version\": 0, \"note\": \"The supplier fixed it.\"}");
    assertThat(closed.statusCode()).as(closed.body()).isEqualTo(200);
    assertThat(admin.post(url, "{\"version\": 1, \"note\": \"Again\"}").statusCode())
        .isEqualTo(422);

    assertThat(ours(admin, false)).isEmpty();
    assertThat(ours(admin, true)).hasSize(1);
    JsonNode log =
        json(admin.get("/api/v1/admin/log?targetId=" + open.path("id").asString())).path("items");
    assertThat(log.get(0).path("action").asString()).isEqualTo("REPORT_CLOSED");
    assertThat(log.get(0).path("reason").asString()).isEqualTo("The supplier fixed it.");
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM marketplace.listing WHERE supplier_id = ?",
                String.class,
                supplierId))
        .isEqualTo("LISTED");
  }

  @Test
  void theSameThingIsReportedOnceWhileItIsOpen() {
    assertReceived(report("supplierId", supplierId.toString(), "reason", "FAKE_COMPANY"));
    assertReceived(report("supplierId", supplierId.toString(), "reason", "OFFENSIVE"));
    assertThat(stored()).isEqualTo(1);

    assertReceived(report("productId", pipe, "reason", "NOT_ALLOWED"));
    assertThat(stored()).isEqualTo(2);
  }

  @Test
  void aBuyerSendsAtMostTenADay() {
    for (int i = 0; i < 10; i++) {
      assertReceived(report("productId", product("P" + i), "reason", "NOT_ALLOWED"));
    }

    assertRefused(report("productId", pipe, "reason", "NOT_ALLOWED"), "10 reports a day");

    jdbc.update(
        "UPDATE marketplace.report SET created_at = now() - interval '25 hours'"
            + " WHERE supplier_id = ?",
        supplierId);
    assertReceived(report("productId", pipe, "reason", "NOT_ALLOWED"));
  }

  @Test
  void wrongInputIsRefusedWithTheReason() {
    assertRefused(report("reason", "OFFENSIVE"), "supplierId or the productId");
    assertRefused(report("productId", pipe, "reason", "BAD"), "reason must be one of");
    assertRefused(report("productId", pipe, "reason", "OTHER"), "details are needed");
    assertRefused(
        report("productId", pipe, "reason", "OTHER", "details", "x".repeat(1_001)),
        "at most 1000 characters");
    assertRefused(report("productId", "nope", "reason", "OFFENSIVE"), "Product not found");
    assertRefused(report("supplierId", "nope", "reason", "OFFENSIVE"), "Supplier not found");
    status(jdbc, supplierId, "UNLISTED");
    assertRefused(report("productId", pipe, "reason", "OFFENSIVE"), "Product not found");
    assertRefused(
        report("supplierId", supplierId.toString(), "reason", "OFFENSIVE"), "Supplier not found");
    assertThat(stored()).isZero();
  }

  @Test
  void aSuppliersKeyHasNothingToReport() {
    String key =
        json(supplier.post("/api/v1/agent-keys", "{\"name\": \"Bot\"}")).path("key").asString();
    try (McpSyncClient agent = client(port, key)) {
      assertRefused(
          call(agent, "report_listing", "productId", pipe, "reason", "OFFENSIVE"),
          "only for the marketplace");
    }
  }

  @Test
  void onlyStaffReachReports() {
    assertThat(BrowserClient.open(port).get(REPORTS).statusCode()).isEqualTo(401);
    for (BrowserClient other : List.of(supplier, buyer)) {
      assertThat(other.get(REPORTS).statusCode()).isEqualTo(403);
      assertThat(
              other
                  .post(
                      REPORTS + "/" + UUID.randomUUID() + "/close",
                      "{\"version\": 0, \"note\": \"x\"}")
                  .statusCode())
          .isEqualTo(403);
    }
    BrowserClient admin = signedInAdmin(port, accounts);
    assertThat(
            admin
                .post(
                    REPORTS + "/" + UUID.randomUUID() + "/close",
                    "{\"version\": 0, \"note\": \"x\"}")
                .statusCode())
        .isEqualTo(404);
    assertThat(admin.get(REPORTS + "?size=101").statusCode()).isEqualTo(400);
  }
}
