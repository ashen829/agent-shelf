package com.agentshelf.agentgateway.internal.web;

import com.agentshelf.catalog.MarketplaceFilter;
import com.agentshelf.shared.DomainException;
import io.swagger.v3.oas.annotations.media.Schema;
import java.beans.PropertyEditorSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.WebDataBinder;

/** Filters by product details, as the website offers them and as its address holds them. */
final class DetailFilters {

  static final String DESCRIPTION =
      "Values of the category's fields, each as key:value. The same key again means any of the"
          + " values; key.min:value and key.max:value are a range";

  private static final int MAX_VALUES = 50;
  private static final Pattern FILTER =
      Pattern.compile("([a-z][a-z0-9_]{0,39})(?:\\.(min|max))?:(.+)", Pattern.DOTALL);

  private DetailFilters() {}

  /** Keeps {@code f=size:1,5} one value: Spring would make it two. */
  static void keepCommas(WebDataBinder binder) {
    binder.registerCustomEditor(
        String[].class,
        new PropertyEditorSupport() {
          @Override
          public void setAsText(String text) {
            setValue(new String[] {text});
          }
        });
  }

  /**
   * Values by field key: a list, or min and max. The catalog checks them against the fields.
   *
   * @throws DomainException if one is not written like that
   */
  static Map<String, @Nullable Object> parse(String @Nullable [] sent) {
    if (sent == null) {
      return Map.of();
    }
    if (sent.length > MAX_VALUES) {
      throw new DomainException("Choose at most " + MAX_VALUES + " filter values.");
    }
    Map<String, List<String>> values = new LinkedHashMap<>();
    Map<String, Map<String, String>> ranges = new LinkedHashMap<>();
    for (String filter : sent) {
      Matcher parts = FILTER.matcher(filter);
      if (!parts.matches()) {
        throw new DomainException("A filter must look like key:value.");
      }
      String key = parts.group(1);
      if (parts.group(2) == null) {
        values.computeIfAbsent(key, k -> new ArrayList<>()).add(parts.group(3));
      } else {
        ranges.computeIfAbsent(key, k -> new LinkedHashMap<>()).put(parts.group(2), parts.group(3));
      }
    }
    Map<String, @Nullable Object> filters = new LinkedHashMap<>(values);
    ranges.forEach((key, range) -> {
      if (filters.put(key, range) != null) {
        throw new DomainException("Give values or a range for a field, not both.");
      }
    });
    return filters;
  }

  record FilterOption(String value, long products) {}

  @Schema(
      name = "DetailFilter",
      description =
          "A field to narrow a category by: options to choose from, or a range from min to max")
  record DetailFilter(
      String key,
      String label,
      @Schema(allowableValues = {"TEXT", "NUMBER", "YES_NO", "DATE", "CHOICE", "MULTI_CHOICE"})
          String type,
      @Schema(nullable = true) @Nullable String unit,
      List<FilterOption> options,
      @Schema(nullable = true) @Nullable String min,
      @Schema(nullable = true) @Nullable String max) {}

  @Schema(name = "DetailFilters")
  record Found(List<DetailFilter> items) {
    static Found of(List<MarketplaceFilter> filters) {
      return new Found(
          filters.stream()
              .map(f ->
                  new DetailFilter(
                      f.key(),
                      f.label(),
                      f.type(),
                      f.unit(),
                      f.options().stream()
                          .map(o -> new FilterOption(o.value(), o.products()))
                          .toList(),
                      f.min(),
                      f.max()))
              .toList());
    }
  }
}
