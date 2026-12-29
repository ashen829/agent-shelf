package com.agentshelf;

import static com.agentshelf.catalog.internal.web.ProductApiTestSupport.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.connect.OAuthTestClient;
import java.net.http.HttpResponse;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Puts suppliers in the marketplace and connects buyers' assistants, for tests. */
public final class MarketplaceTestSupport {

  private MarketplaceTestSupport() {}

  /** What a supplier shows to strangers. */
  public record Shown(boolean prices, boolean stock, boolean locations) {
    public static final Shown ALL = new Shown(true, true, true);
    public static final Shown NOTHING = new Shown(false, false, false);
  }

  /** Lists the signed-in supplier as if staff had checked it; returns the supplier's ID. */
  public static UUID list(JdbcTemplate jdbc, BrowserClient supplier, String company, Shown shown) {
    String email = json(supplier.get("/api/v1/auth/me")).path("email").asString();
    UUID id =
        Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT supplier_id FROM identity.app_user WHERE email = ?", UUID.class, email));
    jdbc.update(
        """
        INSERT INTO marketplace.listing (id, supplier_id, status, name, verified_name, verified_at,
            website, verified_website, summary, city, country, contact_email, verified_contact_email, prices_visible,
            stock_visible, locations_visible, created_at, updated_at, version)
        VALUES (?, ?, 'LISTED', ?, ?, now(), 'https://unchecked.example',
            'https://checked.example', 'We sell pipes.', 'Galle', 'LK', 'sales@supplier.example', 'sales@supplier.example',
            ?, ?, ?, now(), now(), 0)
        """,
        UUID.randomUUID(),
        id,
        company + " unchecked",
        company,
        shown.prices(),
        shown.stock(),
        shown.locations());
    return id;
  }

  /** The supplier lets people without an account find its products. */
  public static void allowVisitors(JdbcTemplate jdbc, UUID supplierId) {
    jdbc.update(
        "UPDATE marketplace.listing SET visitors_allowed = true WHERE supplier_id = ?", supplierId);
  }

  /** The supplier also shows them its prices, and what is in stock. */
  public static void showVisitorsPrices(JdbcTemplate jdbc, UUID supplierId) {
    jdbc.update(
        "UPDATE marketplace.listing SET visitors_allowed = true, visitors_see_prices = true"
            + " WHERE supplier_id = ?",
        supplierId);
  }

  public static void status(JdbcTemplate jdbc, UUID supplierId, String status) {
    jdbc.update(
        "UPDATE marketplace.listing SET status = ? WHERE supplier_id = ?", status, supplierId);
  }

  /** Adds a product given as JSON; returns its ID. */
  public static String add(BrowserClient supplier, String product) {
    HttpResponse<String> created = supplier.post("/api/v1/products", product);
    assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
    return json(created).path("id").asString();
  }

  /** The access token of an assistant that a new buyer connected. */
  public static String assistantToken(int port) {
    return new OAuthTestClient(port)
        .connect(BuyerTestSupport.signedInBuyer(port, "Hotel Blue"))
        .path("access_token")
        .asString();
  }
}
