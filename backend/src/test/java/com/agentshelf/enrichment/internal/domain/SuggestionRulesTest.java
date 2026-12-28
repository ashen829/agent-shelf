package com.agentshelf.enrichment.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.agentshelf.catalog.EmptyField;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.domain.ProductSuggestion.Change;
import com.agentshelf.enrichment.internal.domain.SuggestionRules.Checked;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class SuggestionRulesTest {

  private static final ProductSnapshot PIPE =
      new ProductSnapshot(
          UUID.randomUUID(), 2, "PVC-20", "PVC PIPE 20MM", null, "pipes", "PCS", List.of());

  private static Checked check(ProposedChange... proposals) {
    return SuggestionRules.check(PIPE, List.of(proposals));
  }

  @Test
  void acceptsUsefulChangesWithTheOldValue() {
    Checked checked =
        check(
            new ProposedChange("name", "  PVC pipe 20 mm ", "Fixed letter case.", 0.912),
            new ProposedChange("UNIT", "Pcs", "Lower case unit.", 0.5),
            new ProposedChange("category", "Pipes", "Matches your category.", 1),
            new ProposedChange(
                "description", "A 20 mm PVC pipe.\nSold per piece.", "Missing.", 0.5));

    assertThat(checked.dropped()).isZero();
    assertThat(checked.accepted())
        .containsExactly(
            new Change(
                SuggestionField.NAME,
                "PVC PIPE 20MM",
                "PVC pipe 20 mm",
                "Fixed letter case.",
                new BigDecimal("0.91")),
            new Change(
                SuggestionField.UNIT, "PCS", "pcs", "Lower case unit.", new BigDecimal("0.50")),
            new Change(
                SuggestionField.CATEGORY,
                "pipes",
                "Pipes",
                "Matches your category.",
                new BigDecimal("1.00")),
            new Change(
                SuggestionField.DESCRIPTION,
                null,
                "A 20 mm PVC pipe.\nSold per piece.",
                "Missing.",
                new BigDecimal("0.50")));
  }

  @Test
  void dropsFieldsTheModelMayNotChange() {
    assertThat(
            check(
                    new ProposedChange("price", "0", "Cheaper.", 0.9),
                    new ProposedChange("sku", "X", "Shorter.", 0.9),
                    new ProposedChange("stock", "999", "More.", 0.9))
                .dropped())
        .isEqualTo(3);
  }

  @Test
  void dropsValuesThatBreakTheRules() {
    Checked checked =
        check(
            new ProposedChange("name", "PVC PIPE 20MM", "Same as now.", 0.9),
            new ProposedChange("name", "   ", "Blank.", 0.9),
            new ProposedChange("name", "x".repeat(201), "Too long.", 0.9),
            new ProposedChange("name", "Two\nlines", "Line break.", 0.9),
            new ProposedChange("name", "Bell\u0007", "Control character.", 0.9),
            new ProposedChange("unit", "bundle of 12", "Not an allowed unit.", 0.9),
            new ProposedChange("description", "d".repeat(501), "Too long.", 0.9),
            new ProposedChange("category", "Pipes", "", 0.9),
            new ProposedChange("category", "Pipes", "Too sure.", 1.5),
            new ProposedChange("category", "Pipes", "Not a number.", Double.NaN));

    assertThat(checked.accepted()).isEmpty();
    assertThat(checked.dropped()).isEqualTo(10);
  }

  @Test
  void dropsSuggestionsTheModelItselfDoubts() {
    Checked checked =
        check(
            new ProposedChange("category", "Pipes", "Probably pipes.", 0.494),
            new ProposedChange("name", "PVC pipe 20 mm", "Fixed case.", 0.495));

    assertThat(checked.accepted()).extracting(Change::field).containsExactly(SuggestionField.NAME);
    assertThat(checked.dropped()).isOne();
  }

  @Test
  void onlyRespellsOrFillsUnitsAndNeverChangesWhatIsSold() {
    assertThat(unitChange("Nos", "pcs")).isTrue();
    assertThat(unitChange("Nos.", "pcs")).isTrue();
    assertThat(unitChange("PR", "pair")).isTrue();
    assertThat(unitChange("Litres", "l")).isTrue();
    assertThat(unitChange("COIL", "coil")).isTrue();
    assertThat(unitChange(null, "box")).isTrue();
    assertThat(unitChange(" ", "kg")).isTrue();

    assertThat(unitChange("tube", "pcs")).isFalse();
    assertThat(unitChange("tin", "can")).isFalse();
    assertThat(unitChange("COIL", "roll")).isFalse();
    assertThat(unitChange("kg", "g")).isFalse();
    assertThat(unitChange(null, "bundle")).isFalse();
  }

  private static boolean unitChange(@Nullable String current, String suggested) {
    ProductSnapshot product =
        new ProductSnapshot(UUID.randomUUID(), 1, "A", "A", null, null, current, List.of());
    return !SuggestionRules.check(
            product, List.of(new ProposedChange("unit", suggested, "Unit.", 0.9)))
        .accepted()
        .isEmpty();
  }

  @Test
  void canonicalUnitMapsSpellingsToTheStandardUnit() {
    assertThat(SuggestionRules.canonicalUnit("Nos.")).isEqualTo("pcs");
    assertThat(SuggestionRules.canonicalUnit(" PIECE ")).isEqualTo("pcs");
    assertThat(SuggestionRules.canonicalUnit("PR")).isEqualTo("pair");
    assertThat(SuggestionRules.canonicalUnit("KG")).isEqualTo("kg");
    assertThat(SuggestionRules.canonicalUnit("Drum")).isEqualTo("drum");
  }

  @Test
  void neverReplacesTheSuppliersOwnDescription() {
    ProductSnapshot described =
        new ProductSnapshot(
            UUID.randomUUID(), 1, "A", "A", "Supplier text.", null, null, List.of());

    Checked checked =
        SuggestionRules.check(
            described, List.of(new ProposedChange("description", "Better text.", "Nicer.", 0.9)));

    assertThat(checked.accepted()).isEmpty();
  }

  @Test
  void keepsOneChangePerFieldAndCleansReasons() {
    Checked checked =
        check(
            new ProposedChange(
                "name", "PVC pipe 20 mm", "Fixed\ncase.\u0000 " + "r".repeat(400), 0.8),
            new ProposedChange("name", "PVC Pipe 20mm", "Second try.", 0.9));

    assertThat(checked.accepted()).hasSize(1);
    assertThat(checked.dropped()).isEqualTo(1);
    String reason = checked.accepted().getFirst().reason();
    assertThat(reason).startsWith("Fixed case. rrr").hasSize(300).doesNotContain("\u0000");
  }

  private static final ProductSnapshot CAR =
      new ProductSnapshot(
          UUID.randomUUID(),
          1,
          "CAR-7",
          "Toyota Corolla 2015 auto",
          "45,000 km, ABS and airbags. First registered 31/03/2015.",
          "Vehicles",
          "pcs",
          List.of(
              field("year", "Year", "NUMBER", null),
              field("mileage", "Mileage", "NUMBER", "km"),
              field("transmission", "Transmission", "CHOICE", null, "Automatic", "Manual"),
              field("features", "Features", "MULTI_CHOICE", null, "ABS", "Airbags", "Sunroof"),
              field("registered", "Registered", "DATE", null),
              field("sold_as_is", "Sold as is", "YES_NO", null),
              field("model", "Model", "TEXT", null),
              field("history", "History", "LONG_TEXT", null)));

  private static EmptyField field(
      String key, String label, String type, @Nullable String unit, String... choices) {
    return new EmptyField(key, label, type, unit, List.of(choices));
  }

  private static ProposedChange custom(String key, String value) {
    return ProposedChange.forCustomField(key, value, "It is in the text.", 0.9);
  }

  @Test
  void acceptsCustomFieldValuesInTheirStandardForm() {
    Checked checked =
        SuggestionRules.check(
            CAR,
            List.of(
                custom("year", "2015"),
                custom("mileage", "45000"),
                custom("transmission", "automatic"),
                custom("features", "airbags; abs"),
                custom("registered", "2015-03-31"),
                custom("sold_as_is", "YES"),
                custom("model", " Corolla ")));

    assertThat(checked.dropped()).isZero();
    assertThat(checked.accepted()).allMatch(c -> c.field() == SuggestionField.ATTRIBUTE);
    assertThat(checked.accepted()).allMatch(c -> c.oldValue() == null);
    assertThat(checked.accepted())
        .extracting(Change::attributeLabel, Change::newValue)
        .containsExactly(
            tuple("Year", "2015"),
            tuple("Mileage (km)", "45000"),
            tuple("Transmission", "Automatic"),
            tuple("Features", "ABS; Airbags"),
            tuple("Registered", "2015-03-31"),
            tuple("Sold as is", "yes"),
            tuple("Model", "Corolla"));
  }

  @Test
  void dropsNumbersAndDatesThatAreNotInTheProductText() {
    assertThat(
            SuggestionRules.check(
                    CAR,
                    List.of(
                        custom("year", "2016"),
                        custom("mileage", "45"),
                        custom("registered", "2019-03-31")))
                .dropped())
        .isEqualTo(3);
  }

  @Test
  void dropsCustomFieldValuesThatDoNotFit() {
    Checked checked =
        SuggestionRules.check(
            CAR,
            List.of(
                custom("price", "2015"),
                custom("transmission", "CVT"),
                custom("features", "ABS; Heated seats"),
                custom("year", "about 2015"),
                custom("registered", "31/03/2015"),
                custom("sold_as_is", "maybe"),
                custom("history", "One owner."),
                custom("model", "Two\nlines"),
                custom("model", "Bell\u0007"),
                custom("model", "x".repeat(501)),
                custom("model", "  "),
                ProposedChange.forCustomField("model", "Corolla", " ", 0.9),
                ProposedChange.forCustomField("model", "Corolla", "Doubtful.", 0.3),
                ProposedChange.forCustomField("model", "Corolla", "Not a number.", Double.NaN)));

    assertThat(checked.accepted()).isEmpty();
    assertThat(checked.dropped()).isEqualTo(14);
  }

  @Test
  void keepsCustomFieldsApartFromProductFieldsAndTakesEachOnce() {
    ProductSnapshot product =
        new ProductSnapshot(
            UUID.randomUUID(),
            1,
            "A",
            "BOLT",
            null,
            null,
            null,
            List.of(field("name", "Trade name", "TEXT", null)));

    Checked checked =
        SuggestionRules.check(
            product,
            List.of(
                new ProposedChange("name", "Bolt", "Letter case.", 0.9),
                custom("name", "Hex bolt"),
                custom("name", "Bolt again"),
                new ProposedChange("attribute", "Sneaky", "Not a field.", 0.9)));

    assertThat(checked.accepted())
        .extracting(Change::field, Change::attributeKey, Change::newValue)
        .containsExactly(
            tuple(SuggestionField.NAME, null, "Bolt"),
            tuple(SuggestionField.ATTRIBUTE, "name", "Hex bolt"));
    assertThat(checked.dropped()).isEqualTo(2);
  }
}
