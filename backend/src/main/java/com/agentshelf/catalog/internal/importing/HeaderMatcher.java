package com.agentshelf.catalog.internal.importing;

import com.agentshelf.catalog.internal.domain.ColumnMapping;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Suggests which column holds which product field, from common header names. */
public final class HeaderMatcher {

  private static final List<String> SKU =
      List.of(
          "sku",
          "itemcode",
          "productcode",
          "code",
          "partno",
          "partnumber",
          "articleno",
          "article",
          "ref");
  private static final List<String> NAME =
      List.of("name", "productname", "itemname", "item", "product", "title");
  private static final List<String> DESCRIPTION = List.of("description", "desc", "details");
  private static final List<String> CATEGORY =
      List.of("category", "productgroup", "group", "type", "family");
  private static final List<String> UNIT = List.of("unit", "uom", "unitofmeasure", "units", "per");
  private static final List<String> PRICE =
      List.of("price", "unitprice", "sellingprice", "wholesaleprice", "rate", "listprice");
  private static final List<String> STOCK =
      List.of(
          "stock",
          "stockqty",
          "qty",
          "quantity",
          "onhand",
          "available",
          "inventory",
          "qtyonhand",
          "quantityonhand",
          "stockonhand",
          "qtyavailable",
          "availableqty",
          "qtyinstock",
          "stocklevel");

  private static final List<String> MINIMUM =
      List.of(
          "minorderqty",
          "minorderquantity",
          "minimumorderqty",
          "minimumorderquantity",
          "moq",
          "minimumorder",
          "minorder",
          "minqty",
          "minimumqty",
          "minquantity",
          "minimumquantity");

  private static final List<String> VARIANT_GROUP =
      List.of(
          "variantgroup",
          "variantof",
          "itemgroupid",
          "parentsku",
          "parentcode",
          "parentitem",
          "stylecode",
          "styleno",
          "stylenumber");

  private static final List<String> LOCATION_NAME =
      List.of("location", "locationname", "place", "address", "city", "town");
  private static final List<String> LATITUDE = List.of("latitude", "lat");
  private static final List<String> LONGITUDE = List.of("longitude", "lng", "lon", "long");
  private static final List<String> COORDINATES =
      List.of("coordinates", "coords", "latlng", "latlong", "gps", "geo");

  private HeaderMatcher() {}

  public static ColumnMapping suggest(List<String> headers) {
    Set<Integer> used = new HashSet<>();
    Integer sku = find(headers, SKU, used);
    Integer name = find(headers, NAME, used);
    Integer description = find(headers, DESCRIPTION, used);
    Integer category = find(headers, CATEGORY, used);
    Integer unit = find(headers, UNIT, used);
    Integer price = find(headers, PRICE, used);
    Integer stock = find(headers, STOCK, used);
    Integer minimum = find(headers, MINIMUM, used);
    Integer variantGroup = find(headers, VARIANT_GROUP, used);
    Integer latitude = find(headers, LATITUDE, used);
    Integer longitude = find(headers, LONGITUDE, used);
    Integer coordinates = find(headers, COORDINATES, used);
    // Suggest a location only in a shape the import accepts; the supplier can still change it.
    boolean pair = latitude != null && longitude != null;
    if (pair) {
      coordinates = null;
    } else {
      latitude = null;
      longitude = null;
    }
    Integer locationName = pair || coordinates != null ? find(headers, LOCATION_NAME, used) : null;
    if (locationName == null) {
      latitude = null;
      longitude = null;
      coordinates = null;
    }
    return new ColumnMapping(
        sku,
        name,
        description,
        category,
        unit,
        price,
        stock,
        minimum,
        variantGroup,
        locationName,
        latitude,
        longitude,
        coordinates);
  }

  /** Exact names first (in order of preference), so "Item code" wins over "Item". */
  private static @Nullable Integer find(
      List<String> headers, List<String> names, Set<Integer> used) {
    for (String name : names) {
      for (int i = 0; i < headers.size(); i++) {
        if (!used.contains(i) && normalize(headers.get(i)).equals(name)) {
          used.add(i);
          return i;
        }
      }
    }
    return null;
  }

  private static String normalize(String header) {
    return header.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
  }
}
