package com.agentshelf.enrichment.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.ProductPrice;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.catalog.SimilarProducts;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class FlagRulesTest {

  private static ProductSnapshot snapshot(UUID id, String sku, String name) {
    return new ProductSnapshot(id, 0, sku, name, null, null, null, List.of());
  }

  private static ProductPrice price(
      String sku, @Nullable String category, @Nullable String unit, String amount) {
    return new ProductPrice(
        UUID.randomUUID(),
        sku,
        category,
        unit,
        new Money(new BigDecimal(amount), new CurrencyCode("LKR")),
        null);
  }

  private static List<ProductPrice> group(
      @Nullable String category, @Nullable String unit, String... amounts) {
    List<ProductPrice> prices = new ArrayList<>();
    for (int i = 0; i < amounts.length; i++) {
      prices.add(price("S" + i, category, unit, amounts[i]));
    }
    return prices;
  }

  @Test
  void flagsNearlyIdenticalNamesWithTheSameNumbers() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    Map<UUID, ProductSnapshot> products =
        Map.of(a, snapshot(a, "PVC-1", "PVC pipe 20 mm"), b, snapshot(b, "PVC-2", "PVC Pipe 20mm"));

    List<FlagDraft> flags =
        FlagRules.duplicates(List.of(new SimilarProducts(a, b, 0.923)), products);

    assertThat(flags).hasSize(1);
    FlagDraft flag = flags.getFirst();
    assertThat(flag.kind()).isEqualTo(FlagKind.DUPLICATE);
    assertThat(flag.productId()).isEqualTo(a);
    assertThat(flag.otherProductId()).isEqualTo(b);
    assertThat(flag.reason()).isEqualTo("The name is 92% like \"PVC Pipe 20mm\" (PVC-2).");
  }

  @Test
  void productsThatDifferInASizeAreNotDuplicates() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    Map<UUID, ProductSnapshot> products =
        Map.of(a, snapshot(a, "A", "PVC pipe 20 mm"), b, snapshot(b, "B", "PVC pipe 25 mm"));

    assertThat(FlagRules.duplicates(List.of(new SimilarProducts(a, b, 0.93)), products)).isEmpty();
  }

  @Test
  void skipsPairsWhoseProductsAreGone() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();

    assertThat(
            FlagRules.duplicates(
                List.of(new SimilarProducts(a, b, 0.9)), Map.of(a, snapshot(a, "A", "Pipe"))))
        .isEmpty();
  }

  @Test
  void comparesNumbersWhateverTheirOrderOrDecimalMark() {
    assertThat(FlagRules.sameVariant("Tape 10 m 12 mm", "tape 12mm 10m")).isTrue();
    assertThat(FlagRules.sameVariant("Paint 2,5 L", "Paint 2.5 L")).isTrue();
    assertThat(FlagRules.sameVariant("Pipe 20 mm", "Pipe 20 mm 20 mm")).isFalse();
    assertThat(FlagRules.sameVariant("Pipe 20 mm", "Pipe")).isFalse();
    assertThat(FlagRules.sameVariant("Pipe 2.5 m", "Pipe 25 m")).isFalse();
  }

  @Test
  void sizeCodesMakeProductsDifferentButUnitsAfterANumberDoNot() {
    assertThat(FlagRules.sameVariant("Work gloves size S leather", "WORK GLOVES SIZE M LEATHER"))
        .isFalse();
    assertThat(FlagRules.sameVariant("Gloves size L", "Gloves size XL")).isFalse();
    assertThat(FlagRules.sameVariant("Gloves - cotton - M", "Gloves - cotton - L")).isFalse();
    assertThat(FlagRules.sameVariant("Work gloves size M leather", "WORK GLOVES SIZE M LEATHER"))
        .isTrue();
    // "m" after a number is metres, not a size.
    assertThat(FlagRules.sameVariant("Steel bar 12 mm 6 m", "STEEL BAR 12 MM 6M")).isTrue();
    assertThat(FlagRules.sameVariant("Cable 100 m coil", "cable 100m coil")).isTrue();
  }

  @Test
  void glovesInDifferentSizesAreNotFlaggedAsDuplicates() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    Map<UUID, ProductSnapshot> products =
        Map.of(
            a, snapshot(a, "G-S", "Work gloves size S leather"),
            b, snapshot(b, "G-M", "WORK GLOVES SIZE M LEATHER"));

    assertThat(FlagRules.duplicates(List.of(new SimilarProducts(a, b, 0.89)), products)).isEmpty();
  }

  @Test
  void flagsAPriceOfZero() {
    List<FlagDraft> flags = FlagRules.oddPrices(List.of(price("FREE", "Pipes", "m", "0")));

    assertThat(flags).hasSize(1);
    assertThat(flags.getFirst().kind()).isEqualTo(FlagKind.ODD_PRICE);
    assertThat(flags.getFirst().reason()).isEqualTo("The price is 0.");
    assertThat(flags.getFirst().otherProductId()).isNull();
  }

  @Test
  void flagsPricesTenTimesAboveOrBelowTheMedianOfTheSameCategoryAndUnit() {
    List<ProductPrice> pipes = group("Pipes", "m", "100", "110", "120", "130", "1500", "5");

    List<FlagDraft> flags = FlagRules.oddPrices(pipes);

    assertThat(flags).hasSize(2);
    assertThat(flags)
        .extracting(FlagDraft::reason)
        .containsExactlyInAnyOrder(
            "The price 1500 is about 13 times higher than the median (115) of \"Pipes\" products sold per m.",
            "The price 5 is about 23 times lower than the median (115) of \"Pipes\" products sold per m.");
  }

  @Test
  void aPriceExactlyTenTimesTheMedianIsOdd() {
    assertThat(FlagRules.oddPrices(group("Tools", "pcs", "10", "10", "10", "10", "100")))
        .hasSize(1);
    assertThat(FlagRules.oddPrices(group("Tools", "pcs", "10", "10", "10", "10", "99"))).isEmpty();
  }

  @Test
  void neverComparesAcrossUnitsOrCategories() {
    List<ProductPrice> prices =
        new ArrayList<>(group("Tape", "roll", "10", "11", "12", "13", "14"));
    prices.add(price("BOX", "Tape", "box", "1200"));
    prices.addAll(group("Cable", "roll", "1000", "1100", "1200", "1300", "1400"));

    assertThat(FlagRules.oddPrices(prices)).isEmpty();
  }

  @Test
  void skipsGroupsTooSmallToSayWhatIsNormal() {
    assertThat(FlagRules.oddPrices(group("Pipes", "m", "100", "100", "100", "9000"))).isEmpty();
  }

  @Test
  void ignoresLetterCaseAndSpellingsOfTheUnitWhenGrouping() {
    List<ProductPrice> prices = new ArrayList<>();
    prices.add(price("A", "Pipes", "pcs", "100"));
    prices.add(price("B", "pipes", "Nos", "100"));
    prices.add(price("C", " PIPES ", "PIECE", "100"));
    prices.add(price("D", "Pipes", "each", "100"));
    prices.add(price("E", "Pipes", "pc.", "5000"));

    List<FlagDraft> flags = FlagRules.oddPrices(prices);

    assertThat(flags).hasSize(1);
    assertThat(flags.getFirst().reason()).contains("5000").contains("50 times higher");
  }

  @Test
  void neverComparesProductsWithoutACategoryButStillFlagsAZeroPrice() {
    List<ProductPrice> prices = new ArrayList<>(group(null, "pcs", "7", "8", "9", "10", "9000"));
    prices.addAll(group("  ", "pcs", "7", "8", "9", "10", "9000"));
    prices.add(price("FREE", null, null, "0"));

    List<FlagDraft> flags = FlagRules.oddPrices(prices);

    assertThat(flags).hasSize(1);
    assertThat(flags.getFirst().reason()).isEqualTo("The price is 0.");
  }

  @Test
  void productsWithoutAUnitAreComparedTogetherInTheirCategory() {
    List<ProductPrice> prices =
        new ArrayList<>(group("Tools", null, "10", "10", "10", "10", "900"));
    prices.add(price("BOX", "Tools", "box", "5000"));

    List<FlagDraft> flags = FlagRules.oddPrices(prices);

    assertThat(flags).hasSize(1);
    assertThat(flags.getFirst().reason()).contains("900").doesNotContain("sold per");
  }

  @Test
  void usesTheMiddleOfTheTwoMiddlePricesForAnEvenCount() {
    List<ProductPrice> prices = group("Pipes", "m", "10", "20", "30", "40", "50", "1000");

    List<FlagDraft> flags = FlagRules.oddPrices(prices);

    assertThat(flags).hasSize(1);
    assertThat(flags.getFirst().reason()).contains("median (35)");
  }

  @Test
  void reasonsStayShortEvenForLongCategoryNames() {
    String longCategory = "c".repeat(100);

    List<FlagDraft> flags =
        FlagRules.oddPrices(group(longCategory, "u".repeat(30), "10", "10", "10", "10", "1000"));

    assertThat(flags.getFirst().reason().length()).isLessThanOrEqualTo(300);
  }
}
