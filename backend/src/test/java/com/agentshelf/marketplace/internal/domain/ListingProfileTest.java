package com.agentshelf.marketplace.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ListingProfileTest {

  private static ListingProfile profile(
      String name, @Nullable String website, @Nullable String email, @Nullable String country) {
    return new ListingProfile(
        name,
        website,
        "PV 1",
        "We sell pipes.",
        "Colombo",
        country,
        email,
        false,
        false,
        false,
        false,
        false);
  }

  private static ListingProfile withWebsite(String website) {
    return profile("Lanka Pipes", website, "sales@example.com", "LK");
  }

  @Test
  void tidiesWhatTheSupplierTyped() {
    ListingProfile p =
        new ListingProfile(
            "  Lanka   Pipes ",
            " ",
            " PV 00123 ",
            " We sell pipes.\r\nSince 1990.\u0007 ",
            " Colombo ",
            "lk",
            "Sales@Example.com",
            true,
            false,
            true,
            false,
            false);

    assertThat(p.name()).isEqualTo("Lanka Pipes");
    assertThat(p.website()).isNull();
    assertThat(p.registrationNumber()).isEqualTo("PV 00123");
    assertThat(p.summary()).isEqualTo("We sell pipes.\nSince 1990.");
    assertThat(p.city()).isEqualTo("Colombo");
    assertThat(p.country()).isEqualTo("LK");
    assertThat(p.contactEmail()).isEqualTo("sales@example.com");
  }

  @ParameterizedTest
  @CsvSource({
    "example.com, https://example.com",
    "HTTPS://WWW.Example.com/, https://www.example.com",
    "http://shop.example.co.uk/About, http://shop.example.co.uk/About",
    "https://example.com/a?utm=1#top, https://example.com/a",
  })
  void rebuildsTheWebsiteFromItsParts(String typed, String stored) {
    assertThat(withWebsite(typed).website()).isEqualTo(stored);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "javascript:alert(1)",
        "javascript://example.com/%0aalert(1)",
        "ftp://example.com",
        "https://paypal.com@evil.example",
        "https://example.com:8443",
        "https://127.0.0.1",
        "https://localhost",
        "https://[::1]",
        "https://exa mple.com",
        "https://",
      })
  void refusesAddressesThatAreNotAPlainPublicSite(String website) {
    assertThatThrownBy(() -> withWebsite(website))
        .isInstanceOfSatisfying(
            DomainException.class, e -> assertThat(e.field()).isEqualTo("website"));
  }

  @Test
  void refusesInvalidValuesUnderTheirField() {
    assertField("name", () -> profile("x", null, null, null));
    assertField("name", () -> profile("Two\nlines", null, null, null));
    assertField("name", () -> profile("x".repeat(101), null, null, null));
    assertField("country", () -> profile("Lanka Pipes", null, null, "XX"));
    assertField("contactEmail", () -> profile("Lanka Pipes", null, "nobody", null));
    assertField("contactEmail", () -> profile("Lanka Pipes", null, "a@b.lk, c@d.lk", null));
  }

  private static void assertField(
      String field, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.field()).isEqualTo(field));
  }

  @Test
  void saysWhatIsMissingBeforeAReview() {
    withWebsite("https://example.com").requireComplete();

    assertField(
        "website", () -> profile("Lanka Pipes", null, "sales@example.com", "LK").requireComplete());
    assertField(
        "contactEmail", () -> profile("Lanka Pipes", "example.com", null, "LK").requireComplete());
    assertField("website", () -> ListingProfile.suggested("Lanka Pipes", null).requireComplete());
  }

  @Test
  void aSuggestionHidesEverythingAndNeverFails() {
    ListingProfile p = ListingProfile.suggested("Odd\u0007Name", "owner@localhost");

    assertThat(p.name()).isEqualTo("Odd Name");
    assertThat(p.contactEmail()).isNull();
    assertThat(p.visitorsSeePrices()).isFalse();
    assertThat(p.pricesVisible() || p.stockVisible() || p.locationsVisible() || p.visitorsAllowed())
        .isFalse();
  }
}
