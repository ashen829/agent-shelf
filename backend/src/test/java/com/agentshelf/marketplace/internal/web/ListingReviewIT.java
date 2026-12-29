package com.agentshelf.marketplace.internal.web;

import static com.agentshelf.AdminTestSupport.signedInAdmin;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.StaffMailbox;
import com.agentshelf.TestcontainersConfiguration;
import com.agentshelf.identity.internal.application.AdminAccounts;
import com.agentshelf.marketplace.ListingDecided;
import com.agentshelf.marketplace.ListingDecided.Decision;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** Staff check, send back, suspend and restore suppliers' listings over HTTP (ADR 0029). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.marketplace.enabled=true")
@Import(TestcontainersConfiguration.class)
class ListingReviewIT {

  private static final String REVIEWS = "/api/v1/admin/listings";
  private static final String CHECKS =
      "\"registrationChecked\": true, \"websiteChecked\": true, \"contactChecked\": true,"
          + " \"productsChecked\": true";

  @LocalServerPort private int port;
  @Autowired private AdminAccounts accounts;
  private BrowserClient admin;
  private BrowserClient supplier;
  private String name;

  @BeforeEach
  void aSupplierInReview() {
    admin = signedInAdmin(port, accounts);
    supplier = signedInSupplier(port, "LKR");
    name = "Pipes " + UUID.randomUUID();
    supplier.post("/api/v1/products", product("PVC-20", "200"));
    save(name, "null");
    supplierStep("submit");
  }

  private void save(String companyName, String version) {
    HttpResponse<String> saved =
        supplier.put(
            "/api/v1/listing",
            """
            {"name": "%s", "website": "example.com", "registrationNumber": "PV 1",
             "summary": "Pipes.", "city": "Colombo", "country": "LK",
             "contactEmail": "sales@example.com", "pricesVisible": false, "stockVisible": false,
             "locationsVisible": false, "visitorsAllowed": false, "visitorsSeePrices": false, "version": %s}
            """
                .formatted(companyName, version));
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
  }

  private JsonNode mine() {
    return json(supplier.get("/api/v1/listing"));
  }

  private void supplierStep(String step) {
    assertThat(
            supplier
                .post("/api/v1/listing/" + step, "{\"version\": " + mine().path("version") + "}")
                .statusCode())
        .isEqualTo(200);
  }

  private JsonNode find(String filter) {
    JsonNode page =
        json(admin.get(REVIEWS + "?filter=" + filter + "&name=" + name.replace(" ", "%20")));
    return page.path("items");
  }

  private String id() {
    return find("ALL").get(0).path("id").asString();
  }

  private long version() {
    return json(admin.get(REVIEWS + "/" + id())).path("version").asLong();
  }

  private HttpResponse<String> approve(long version) {
    return admin.post(
        REVIEWS + "/" + id() + "/approve", "{\"version\": %d, %s}".formatted(version, CHECKS));
  }

  private HttpResponse<String> decide(String step, String reason) {
    return admin.post(
        REVIEWS + "/" + id() + "/" + step,
        "{\"version\": %d, \"reason\": \"%s\"}".formatted(version(), reason));
  }

  private ListingDecided lastDecision() {
    String supplierId =
        json(supplier.get("/api/v1/auth/me")).path("supplier").path("id").asString();
    return StaffMailbox.decisions(UUID.fromString(supplierId)).getLast();
  }

  @Test
  void approvesAWaitingSupplierAndLogsIt() {
    assertThat(find("WAITING")).hasSize(1);
    JsonNode review = json(admin.get(REVIEWS + "/" + id()));
    assertThat(review.path("registrationNumber").asString()).isEqualTo("PV 1");
    assertThat(review.path("accountName").asString()).isEqualTo("Catalog Test");
    assertThat(review.path("checked").isNull()).isTrue();

    HttpResponse<String> approved = approve(version());

    assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
    assertThat(json(approved).path("checked").path("name").asString()).isEqualTo(name);
    assertThat(mine().path("status").asString()).isEqualTo("LISTED");
    assertThat(find("WAITING")).isEmpty();
    assertThat(find("LISTED")).hasSize(1);
    assertThat(lastDecision().decision()).isEqualTo(Decision.APPROVED);
    JsonNode log = json(admin.get("/api/v1/admin/log?targetId=" + id())).path("items");
    assertThat(log).hasSize(1);
    assertThat(log.get(0).path("action").asString()).isEqualTo("LISTING_APPROVED");
    assertThat(log.get(0).path("targetName").asString()).isEqualTo(name);
  }

  @Test
  void anApprovalNeedsEveryCheckAndTheVersionStaffSaw() {
    long seen = version();
    HttpResponse<String> unchecked =
        admin.post(
            REVIEWS + "/" + id() + "/approve",
            "{\"version\": %d, %s}"
                .formatted(
                    seen, CHECKS.replace("\"websiteChecked\": true", "\"websiteChecked\": false")));
    assertThat(unchecked.statusCode()).isEqualTo(400);

    supplierStep("withdraw");
    save("Another " + name, mine().path("version").toString());
    supplierStep("submit");

    assertThat(approve(seen).statusCode()).as("Not what staff looked at").isEqualTo(409);
    assertThat(mine().path("status").asString()).isEqualTo("IN_REVIEW");
  }

  @Test
  void sendsASupplierBackWithTheReason() {
    assertThat(decide("send-back", " ").statusCode()).as("A reason is needed").isEqualTo(400);

    assertThat(decide("send-back", "The website is not yours.").statusCode()).isEqualTo(200);

    assertThat(mine().path("status").asString()).isEqualTo("DRAFT");
    assertThat(mine().path("staffMessage").asString()).isEqualTo("The website is not yours.");
    assertThat(lastDecision().decision()).isEqualTo(Decision.SENT_BACK);
    assertThat(lastDecision().message()).isEqualTo("The website is not yours.");
    assertThat(approve(version()).statusCode()).as("Nothing waits").isEqualTo(422);
  }

  @Test
  void checksChangedCompanyDetailsOfAPublicSupplier() {
    approve(version());
    save("New " + name, mine().path("version").toString());

    JsonNode waiting = find("WAITING").get(0);
    assertThat(waiting.path("changesInReview").asBoolean()).isTrue();
    JsonNode review = json(admin.get(REVIEWS + "/" + id()));
    assertThat(review.path("name").asString()).isEqualTo("New " + name);
    assertThat(review.path("checked").path("name").asString()).isEqualTo(name);

    assertThat(decide("send-back", "Not your name.").statusCode()).isEqualTo(200);

    assertThat(mine().path("status").asString()).isEqualTo("LISTED");
    assertThat(mine().path("name").asString()).isEqualTo(name);
    assertThat(lastDecision().decision()).isEqualTo(Decision.CHANGES_REFUSED);
  }

  @Test
  void suspendsAndLiftsWhileTheDashboardKeepsWorking() {
    approve(version());

    assertThat(decide("suspend", "Reported by buyers.").statusCode()).isEqualTo(200);
    assertThat(mine().path("status").asString()).isEqualTo("SUSPENDED");
    assertThat(supplier.get("/api/v1/products").statusCode()).isEqualTo(200);
    assertThat(lastDecision().decision()).isEqualTo(Decision.SUSPENDED);

    assertThat(decide("lift", "Settled by phone.").statusCode()).isEqualTo(200);
    assertThat(mine().path("status").asString()).isEqualTo("UNLISTED");
    assertThat(lastDecision().message()).as("The reason for a lift stays inside").isNull();
    supplierStep("put-back");
    assertThat(mine().path("status").asString()).isEqualTo("LISTED");
  }

  @Test
  void staffSeeProductsWithoutPricesStockOrPrivateFields() {
    JsonNode category =
        json(
            supplier.post(
                "/api/v1/categories",
                """
                {"name": "Cars", "fields": [
                  {"key": "year", "label": "Year", "type": "NUMBER", "marketplaceVisible": true},
                  {"key": "cost", "label": "Cost to us", "type": "NUMBER"}]}
                """));
    assertThat(category.path("id").isMissingNode()).isFalse();
    HttpResponse<String> car =
        supplier.post(
            "/api/v1/products",
            """
            {"sku": "CAR-1", "name": "Aqua", "category": "Cars", "price": "98765432.25", "stockQty": 1234567891,
             "attributes": {"year": "2015", "cost": "76543219.75"}}
            """);
    assertThat(car.statusCode()).as(car.body()).isEqualTo(201);

    HttpResponse<String> products = admin.get(REVIEWS + "/" + id() + "/products");

    assertThat(products.statusCode()).isEqualTo(200);
    JsonNode aqua = json(products).path("items").get(0);
    assertThat(aqua.path("sku").asString()).isEqualTo("CAR-1");
    assertThat(aqua.path("fields")).hasSize(1);
    assertThat(aqua.path("fields").get(0).path("value").asString()).isEqualTo("2015");
    assertThat(products.body()).doesNotContain("98765432", "76543219", "Cost to us", "1234567891");
    assertThat(json(products).path("totalItems").asInt()).isEqualTo(2);
  }

  @Test
  void theNameSearchTakesWildcardsLiterally() {
    assertThat(json(admin.get(REVIEWS + "?filter=ALL&name=%25" + UUID.randomUUID())).path("items"))
        .isEmpty();
    assertThat(admin.get(REVIEWS + "?filter=NOPE").statusCode()).isEqualTo(400);
  }

  @ParameterizedTest
  @ValueSource(strings = {"approve", "send-back", "suspend", "lift"})
  void suppliersAndStrangersCannotDecide(String step) {
    String url = REVIEWS + "/" + id() + "/" + step;
    String body = "{\"version\": 1, \"reason\": \"x\", %s}".formatted(CHECKS);

    assertThat(supplier.post(url, body).statusCode()).isEqualTo(403);
    assertThat(BrowserClient.open(port).post(url, body).statusCode()).isEqualTo(401);
    assertThat(admin.post(REVIEWS + "/" + UUID.randomUUID() + "/" + step, body).statusCode())
        .isEqualTo(404);
    assertThat(supplier.get(REVIEWS + "/" + id()).statusCode()).isEqualTo(403);
    assertThat(supplier.get(REVIEWS + "/" + id() + "/products").statusCode()).isEqualTo(403);
  }
}
