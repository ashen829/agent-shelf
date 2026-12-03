package com.agentshelf.enrichment.internal.domain;

import com.agentshelf.catalog.ProductPrice;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.catalog.SimilarProducts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plain, repeatable checks that point out products worth a second look. No AI: the same catalog
 * always gives the same flags, and each flag's reason says exactly why.
 */
public final class FlagRules {

  /** Names this alike (pg_trgm similarity) are candidates for a duplicate. */
  public static final double MIN_NAME_SIMILARITY = 0.8;

  /** Fewer products than this in a category and unit: too few to say what a normal price is. */
  static final int MIN_GROUP_SIZE = 5;

  /** A price this many times above or below the median is odd. */
  static final BigDecimal ODD_FACTOR = BigDecimal.TEN;

  private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)?");
  private static final int MAX_REASON = 300;

  private FlagRules() {}

  /**
   * Pairs of products with nearly the same name AND the same numbers in it. Sizes and quantities
   * are numbers, and products that differ in them are different products: "PVC pipe 20 mm" and "PVC
   * pipe 25 mm" are not duplicates.
   */
  public static List<FlagDraft> duplicates(
      List<SimilarProducts> pairs, Map<UUID, ProductSnapshot> products) {
    List<FlagDraft> flags = new ArrayList<>();
    for (SimilarProducts pair : pairs) {
      ProductSnapshot first = products.get(pair.first());
      ProductSnapshot second = products.get(pair.second());
      if (first == null || second == null || !sameNumbers(first.name(), second.name())) {
        continue;
      }
      int percent = (int) Math.round(pair.similarity() * 100);
      flags.add(
          new FlagDraft(
              FlagKind.DUPLICATE,
              pair.first(),
              pair.second(),
              cut(
                  "The name is %d%% like %s (%s)."
                      .formatted(percent, quote(second.name()), second.sku()))));
    }
    return List.copyOf(flags);
  }

  /** True when both names contain the same numbers, in any order ("20 mm 10 m" = "10 m 20 mm"). */
  public static boolean sameNumbers(String a, String b) {
    return numbers(a).equals(numbers(b));
  }

  private static List<String> numbers(String name) {
    List<String> found = new ArrayList<>();
    Matcher matcher = NUMBER.matcher(name.toLowerCase(Locale.ROOT));
    while (matcher.find()) {
      found.add(matcher.group().replace(',', '.'));
    }
    Collections.sort(found);
    return found;
  }

  /**
   * Products priced at zero, and products whose price is at least ten times above or below the
   * median of their category and unit. Products are only compared with products sold in the same
   * unit, so a box price is never compared with a single-piece price. Groups with fewer than five
   * products are skipped.
   */
  public static List<FlagDraft> oddPrices(List<ProductPrice> prices) {
    List<FlagDraft> flags = new ArrayList<>();
    Map<String, List<ProductPrice>> groups = new HashMap<>();
    for (ProductPrice p : prices) {
      if (p.price().amount().signum() == 0) {
        flags.add(new FlagDraft(FlagKind.ODD_PRICE, p.id(), null, "The price is 0."));
      } else {
        groups.computeIfAbsent(groupKey(p), k -> new ArrayList<>()).add(p);
      }
    }
    for (List<ProductPrice> group : groups.values()) {
      if (group.size() < MIN_GROUP_SIZE) {
        continue;
      }
      BigDecimal median = median(group);
      for (ProductPrice p : group) {
        BigDecimal price = p.price().amount();
        if (price.compareTo(median.multiply(ODD_FACTOR)) >= 0) {
          flags.add(oddPrice(p, median, price.divide(median, 1, RoundingMode.HALF_UP), "higher"));
        } else if (price.multiply(ODD_FACTOR).compareTo(median) <= 0) {
          flags.add(oddPrice(p, median, median.divide(price, 1, RoundingMode.HALF_UP), "lower"));
        }
      }
    }
    flags.sort(
        Comparator.comparing(FlagDraft::kind)
            .thenComparing(FlagDraft::productId)
            .thenComparing(FlagDraft::reason));
    return List.copyOf(flags);
  }

  private static FlagDraft oddPrice(
      ProductPrice p, BigDecimal median, BigDecimal times, String direction) {
    String where = p.category() == null ? "products" : quote(p.category()) + " products";
    String unit = p.unit() == null ? "" : " sold per " + p.unit();
    return new FlagDraft(
        FlagKind.ODD_PRICE,
        p.id(),
        null,
        cut(
            "The price %s is about %s times %s than the median (%s) of %s%s."
                .formatted(
                    plain(p.price().amount()),
                    times.stripTrailingZeros().toPlainString(),
                    direction,
                    plain(median),
                    where,
                    unit)));
  }

  private static String groupKey(ProductPrice p) {
    return (p.category() == null ? "" : p.category().strip().toLowerCase(Locale.ROOT))
        + "\u0000"
        + (p.unit() == null ? "" : p.unit().strip().toLowerCase(Locale.ROOT));
  }

  private static BigDecimal median(List<ProductPrice> group) {
    List<BigDecimal> sorted = group.stream().map(p -> p.price().amount()).sorted().toList();
    int middle = sorted.size() / 2;
    return sorted.size() % 2 == 1
        ? sorted.get(middle)
        : sorted.get(middle - 1).add(sorted.get(middle)).divide(BigDecimal.TWO);
  }

  private static String plain(BigDecimal amount) {
    return amount.stripTrailingZeros().toPlainString();
  }

  private static String quote(String text) {
    return "\"" + text + "\"";
  }

  /** Reasons are shown to the supplier and contain product text: keep them short. */
  private static String cut(String reason) {
    return reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) : reason;
  }
}
