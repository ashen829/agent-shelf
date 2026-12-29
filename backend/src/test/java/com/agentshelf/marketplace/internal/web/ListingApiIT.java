package com.agentshelf.marketplace.internal.web;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.product;
import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.signedInSupplier;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.BrowserClient;
import com.agentshelf.TestcontainersConfiguration;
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
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** A supplier's marketplace listing over HTTP: profile, review request, taking down, isolation. */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "agentshelf.marketplace.enabled=true")
@Import(TestcontainersConfiguration.class)
class ListingApiIT {

  private static final String LISTING = "/api/v1/listing";

  @LocalServerPort private int port;
  @Autowired private JdbcTemplate jdbc;
  private BrowserClient supplier;

  @BeforeEach
  void aSupplierWithAProduct() {
    supplier = signedInSupplier(port, "LKR");
    assertThat(supplier.post("/api/v1/products", product("PVC-20", "200")).statusCode())
        .isEqualTo(201);
  }

  private static String profile(String name, String website, String version) {
    return """
    {"name": "%s", "website": %s, "registrationNumber": "PV 00123",
     "summary": "Pipes and fittings for builders.", "city": "Colombo", "country": "LK",
     "contactEmail": "sales@example.com", "pricesVisible": true, "stockVisible": false,
     "locationsVisible": false, "visitorsAllowed": false, "visitorsSeePrices": false, "version": %s}
    """
        .formatted(name, website, version);
  }

  private long save(String name, String website, String version) {
    HttpResponse<String> saved = supplier.put(LISTING, profile(name, website, version));
    assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
    return json(saved).path("version").asLong();
  }

  private HttpResponse<String> step(String path, long version) {
    return supplier.post(LISTING + "/" + path, "{\"version\": %d}".formatted(version));
  }

  private String supplierId() {
    return json(supplier.get("/api/v1/auth/me")).path("supplier").path("id").asString();
  }

  /** What staff do in the admin console (slice 9c). */
  private void checkedByStaff() {
    int rows =
        jdbc.update(
            """
            UPDATE marketplace.listing SET status = 'LISTED', submitted_at = NULL,
                verified_name = name, verified_website = website,
                verified_registration = registration_number,
                verified_contact_email = contact_email, verified_at = now(),
                version = version + 1
            WHERE supplier_id = ?
            """,
            UUID.fromString(supplierId()));
    assertThat(rows).isEqualTo(1);
  }

  @Test
  void startsWithASuggestionThatHidesEverything() {
    JsonNode body = json(supplier.get(LISTING));

    assertThat(body.path("enabled").asBoolean()).isTrue();
    assertThat(body.path("status").asString()).isEqualTo("DRAFT");
    assertThat(body.path("name").asString()).isEqualTo("Catalog Test");
    assertThat(body.path("contactEmail").asString()).startsWith("catalog-");
    assertThat(body.path("pricesVisible").asBoolean()).isFalse();
    assertThat(body.path("stockVisible").asBoolean()).isFalse();
    assertThat(body.path("locationsVisible").asBoolean()).isFalse();
    assertThat(body.path("hasProducts").asBoolean()).isTrue();
    assertThat(body.path("version").isNull()).isTrue();
  }

  @Test
  void goesFromDraftToReviewAndBack() {
    long version = save("Lanka Pipes", "\"example.com\"", "null");

    HttpResponse<String> submitted = step("submit", version);
    assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
    JsonNode inReview = json(submitted);
    assertThat(inReview.path("status").asString()).isEqualTo("IN_REVIEW");
    assertThat(inReview.path("website").asString()).isEqualTo("https://example.com");
    assertThat(inReview.path("submittedAt").isNull()).isFalse();
    long reviewing = inReview.path("version").asLong();

    assertThat(
            supplier.put(LISTING, profile("Other", "null", String.valueOf(reviewing))).statusCode())
        .isEqualTo(422);
    assertThat(step("submit", reviewing).statusCode()).isEqualTo(422);
    assertThat(step("put-back", reviewing).statusCode()).isEqualTo(422);

    JsonNode draft = json(step("withdraw", reviewing));
    assertThat(draft.path("status").asString()).isEqualTo("DRAFT");
    assertThat(draft.path("submittedAt").isNull()).isTrue();
  }

  @Test
  void anIncompleteListingSaysWhatIsMissing() {
    long version = save("Lanka Pipes", "null", "null");

    HttpResponse<String> refused = step("submit", version);

    assertThat(refused.statusCode()).isEqualTo(422);
    assertThat(json(refused).path("errors").get(0).path("field").asString()).isEqualTo("website");
  }

  @Test
  void aSupplierWithoutProductsCannotBeListed() {
    supplier = signedInSupplier(port, "LKR");
    long version = save("Empty Traders", "\"example.com\"", "null");

    assertThat(json(supplier.get(LISTING)).path("hasProducts").asBoolean()).isFalse();
    assertThat(step("submit", version).statusCode()).isEqualTo(422);
  }

  @Test
  void aListedSupplierTakesItsListingDownAndPutsItBack() {
    save("Lanka Pipes", "\"example.com\"", "null");
    checkedByStaff();
    long listed = json(supplier.get(LISTING)).path("version").asLong();

    JsonNode down = json(step("take-down", listed));
    assertThat(down.path("status").asString()).isEqualTo("UNLISTED");

    JsonNode up = json(step("put-back", down.path("version").asLong()));
    assertThat(up.path("status").asString()).isEqualTo("LISTED");
  }

  @Test
  void changedCompanyDetailsOfAListedSupplierWaitForStaff() {
    save("Lanka Pipes", "\"example.com\"", "null");
    checkedByStaff();
    long listed = json(supplier.get(LISTING)).path("version").asLong();

    long same = save("Lanka Pipes", "\"example.com\"", String.valueOf(listed));
    assertThat(json(supplier.get(LISTING)).path("changesInReview").asBoolean()).isFalse();

    long renamed = save("Big Bank", "\"example.com\"", String.valueOf(same));
    JsonNode waiting = json(supplier.get(LISTING));
    assertThat(waiting.path("status").asString()).isEqualTo("LISTED");
    assertThat(waiting.path("changesInReview").asBoolean()).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT verified_name FROM marketplace.listing WHERE supplier_id = ?",
                String.class,
                UUID.fromString(supplierId())))
        .isEqualTo("Lanka Pipes");

    // Undoing the change needs no check.
    save("Lanka Pipes", "\"example.com\"", String.valueOf(renamed));
    assertThat(json(supplier.get(LISTING)).path("changesInReview").asBoolean()).isFalse();
  }

  @Test
  void aCheckedListingStaysComplete() {
    save("Lanka Pipes", "\"example.com\"", "null");
    checkedByStaff();
    long listed = json(supplier.get(LISTING)).path("version").asLong();

    assertThat(
            supplier
                .put(LISTING, profile("Lanka Pipes", "null", String.valueOf(listed)))
                .statusCode())
        .isEqualTo(422);
  }

  @Test
  void aSuspendedListingCannotBeChanged() {
    save("Lanka Pipes", "\"example.com\"", "null");
    jdbc.update(
        "UPDATE marketplace.listing SET status = 'SUSPENDED' WHERE supplier_id = ?",
        UUID.fromString(supplierId()));
    long version = json(supplier.get(LISTING)).path("version").asLong();

    assertThat(
            supplier
                .put(LISTING, profile("Lanka Pipes", "null", String.valueOf(version)))
                .statusCode())
        .isEqualTo(422);
    assertThat(step("put-back", version).statusCode()).isEqualTo(422);
    assertThat(step("submit", version).statusCode()).isEqualTo(422);
  }

  @Test
  void detectsLostUpdates() {
    long first = save("Lanka Pipes", "\"example.com\"", "null");
    save("Lanka Pipes Ltd", "\"example.com\"", String.valueOf(first));

    assertThat(supplier.put(LISTING, profile("Old", "null", String.valueOf(first))).statusCode())
        .isEqualTo(409);
    assertThat(supplier.put(LISTING, profile("New", "null", "null")).statusCode()).isEqualTo(409);
    assertThat(step("submit", first).statusCode()).isEqualTo(409);
  }

  @Test
  void refusesInvalidInput() {
    assertThat(supplier.put(LISTING, "{\"name\": \"Lanka Pipes\"}").statusCode()).isEqualTo(400);
    HttpResponse<String> link =
        supplier.put(LISTING, profile("Lanka Pipes", "\"javascript:alert(1)\"", "null"));
    assertThat(link.statusCode()).isEqualTo(422);
    assertThat(json(link).path("errors").get(0).path("field").asString()).isEqualTo("website");
    assertThat(supplier.post(LISTING + "/submit", "{}").statusCode()).isEqualTo(400);
  }

  @Test
  void onlyTheOwnerChangesTheListing() {
    long version = save("Lanka Pipes", "\"example.com\"", "null");
    String email = json(supplier.get("/api/v1/auth/me")).path("email").asString();
    jdbc.update("UPDATE identity.app_user SET role = 'STAFF' WHERE email = ?", email);
    BrowserClient staff = BrowserClient.open(port);
    assertThat(
            staff
                .post(
                    "/api/v1/auth/login",
                    "{\"email\": \"%s\", \"password\": \"a long enough password\"}"
                        .formatted(email))
                .statusCode())
        .isEqualTo(200);

    assertThat(staff.get(LISTING).statusCode()).isEqualTo(200);
    assertThat(staff.put(LISTING, profile("Mine", "null", String.valueOf(version))).statusCode())
        .isEqualTo(403);
    assertThat(staff.post(LISTING + "/submit", "{\"version\": %d}".formatted(version)).statusCode())
        .isEqualTo(403);
  }

  @ParameterizedTest
  @ValueSource(strings = {"submit", "withdraw", "take-down", "put-back"})
  void needsASignedInSupplierWithASavedListing(String path) {
    assertThat(step(path, 0).statusCode()).isEqualTo(422);
    assertThat(BrowserClient.open(port).post(LISTING + "/" + path, "{\"version\": 0}").statusCode())
        .isEqualTo(401);
    assertThat(BrowserClient.open(port).get(LISTING).statusCode()).isEqualTo(401);
  }

  @Test
  void oneSupplierNeverSeesOrChangesAnothersListing() {
    long version = save("Lanka Pipes", "\"example.com\"", "null");
    BrowserClient other = signedInSupplier(port, "EUR");

    JsonNode theirs = json(other.get(LISTING));
    assertThat(theirs.path("name").asString()).isEqualTo("Catalog Test");
    assertThat(theirs.path("website").isNull()).isTrue();
    assertThat(theirs.path("hasProducts").asBoolean()).isFalse();
    assertThat(theirs.path("version").isNull()).isTrue();
    assertThat(other.post(LISTING + "/submit", "{\"version\": %d}".formatted(version)).statusCode())
        .isEqualTo(422);
    assertThat(
            other.put(LISTING, profile("Taken over", "null", String.valueOf(version))).statusCode())
        .isEqualTo(409);

    assertThat(json(supplier.get(LISTING)).path("name").asString()).isEqualTo("Lanka Pipes");
  }

  @Test
  void countsTheFieldsBuyersSeeAndStartsWithThemHidden() {
    HttpResponse<String> created =
        supplier.post(
            "/api/v1/categories",
            """
            {"name": "Cars", "fields": [
              {"key": "year", "label": "Year", "type": "NUMBER", "marketplaceVisible": true},
              {"key": "cost", "label": "Cost to us", "type": "NUMBER"}]}
            """);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    JsonNode fields = json(created).path("fields");
    assertThat(fields.get(0).path("marketplaceVisible").asBoolean()).isTrue();
    assertThat(fields.get(1).path("marketplaceVisible").asBoolean()).isFalse();

    JsonNode listing = json(supplier.get(LISTING));
    assertThat(listing.path("visibleFields").asInt()).isEqualTo(1);
    assertThat(listing.path("hiddenFields").asInt()).isEqualTo(1);
  }

  @Test
  void fieldsOfAStarterTemplateAreVisibleFromTheStart() {
    JsonNode templates = json(supplier.get("/api/v1/category-templates?size=100")).path("items");

    assertThat(templates).isNotEmpty();
    templates.forEach(t ->
        t.path("fields")
            .forEach(f -> assertThat(f.path("marketplaceVisible").asBoolean()).isTrue()));
  }
}
