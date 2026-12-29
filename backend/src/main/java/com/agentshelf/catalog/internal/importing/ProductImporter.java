package com.agentshelf.catalog.internal.importing;

import com.agentshelf.catalog.internal.application.CategoryResolver;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.ColumnMapping;
import com.agentshelf.catalog.internal.domain.FieldColumn;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.ImportError;
import com.agentshelf.catalog.internal.domain.ImportJob;
import com.agentshelf.catalog.internal.domain.Product;
import com.agentshelf.catalog.internal.domain.ProductAttributes;
import com.agentshelf.catalog.internal.domain.ProductDetails;
import com.agentshelf.catalog.internal.domain.ProductLocation;
import com.agentshelf.catalog.internal.domain.ProductRuleViolation;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ImportErrorRepository;
import com.agentshelf.catalog.internal.persistence.ProductRepository;
import com.agentshelf.shared.CurrencyCode;
import com.agentshelf.shared.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Applies one batch of rows to one supplier's products: adds new SKUs, updates existing ones,
 * records rows that break a rule. Runs inside the caller's transaction.
 */
@Component
public class ProductImporter {

  private final ProductRepository products;
  private final ImportErrorRepository errors;
  private final CategoryResolver categories;
  private final CategoryRepository categoryRepository;

  ProductImporter(
      ProductRepository products,
      ImportErrorRepository errors,
      CategoryResolver categories,
      CategoryRepository categoryRepository) {
    this.products = products;
    this.errors = errors;
    this.categories = categories;
    this.categoryRepository = categoryRepository;
  }

  /** Counts for one batch. */
  /** One batch's counts. {@code skipped}: field values whose row's category has no such field. */
  public record BatchResult(int created, int updated, int unchanged, int failed, int skipped) {}

  /** A row's field values after reading its cells, and how many were skipped. */
  private record RowValues(ProductAttributes values, int skipped) {}

  /**
   * @param firstRowBySku lower-cased SKU -> first row it appeared on, across the whole file, to
   *     report duplicates. Updated by this call.
   */
  public BatchResult importBatch(
      ImportJob job,
      CurrencyCode currency,
      List<CsvReader.Row> rows,
      Map<String, Long> firstRowBySku) {
    ColumnMapping mapping = job.mapping();
    Map<String, Product> existing = existingProducts(job, mapping, rows);
    int created = 0;
    int updated = 0;
    int unchanged = 0;
    List<ImportError> failures = new ArrayList<>();
    // One lookup per category name in a batch, however many rows use it.
    Map<String, Category> resolved = new HashMap<>();
    // With one category for every row (ADR 0024), the file's category column is not used.
    Category target = targetCategory(job);
    List<FieldColumn> fields = job.fieldColumns();
    int skipped = 0;

    for (CsvReader.Row row : rows) {
      String sku = cell(row, mapping.sku());
      String key = sku.strip().toLowerCase(Locale.ROOT);
      try {
        Long firstRow = key.isEmpty() ? null : firstRowBySku.putIfAbsent(key, row.rowNumber());
        if (firstRow != null) {
          throw new ProductRuleViolation(
              "sku",
              "SKU "
                  + CellParser.shorten(sku)
                  + " is already on row "
                  + firstRow
                  + " of this file.");
        }
        Product product = existing.get(key);
        ProductDetails read = details(row, mapping, job.decimalSeparator(), currency, product);
        Category category = target != null ? target : category(job, read.category(), resolved);
        ProductDetails details = read.withCategory(category == null ? null : category.name());
        List<FieldDefinition> template = category == null ? List.of() : category.fieldDefinitions();
        ProductAttributes current =
            product == null ? ProductAttributes.EMPTY : product.attributes().retainFor(template);
        RowValues values =
            values(row, fields, template, current, product == null, job.decimalSeparator());
        ProductLocation location =
            mapping.hasLocation()
                ? location(row, mapping, job.decimalSeparator())
                : product == null ? null : product.location();
        if (product == null) {
          Product added = new Product(job.supplierId(), details, Instant.now());
          added.assignCategory(category);
          added.setAttributes(values.values());
          added.setLocation(location);
          products.save(added);
          existing.put(key, added);
          created++;
        } else if (product.isActive()
            && product.hasDetails(details)
            && Objects.equals(product.categoryId(), category == null ? null : category.id())
            && product.attributes().equals(values.values())
            && Objects.equals(product.location(), location)) {
          unchanged++;
        } else {
          product.update(details);
          product.assignCategory(category);
          product.setAttributes(values.values());
          product.setLocation(location);
          product.restore();
          updated++;
        }
        skipped += values.skipped();
      } catch (ProductRuleViolation e) {
        failures.add(
            new ImportError(
                job, row.rowNumber(), e.field(), String.valueOf(e.getMessage()), raw(job, row)));
      }
    }
    errors.saveAll(failures);
    return new BatchResult(created, updated, unchanged, failures.size(), skipped);
  }

  /**
   * The row's location: a name and coordinates, from latitude and longitude columns or one "lat,
   * lng" column. A row with all of them empty has no location; a row with only some is an error.
   */
  private static @Nullable ProductLocation location(
      CsvReader.Row row, ColumnMapping mapping, char decimalSeparator) {
    String name = cell(row, mapping.locationName()).strip();
    String coordinates = cell(row, mapping.coordinates()).strip();
    String latitude = cell(row, mapping.latitude()).strip();
    String longitude = cell(row, mapping.longitude()).strip();
    if (name.isEmpty() && coordinates.isEmpty() && latitude.isEmpty() && longitude.isEmpty()) {
      return null;
    }
    BigDecimal lat;
    BigDecimal lng;
    if (mapping.coordinates() != null) {
      if (coordinates.isEmpty()) {
        throw new ProductRuleViolation("location.coordinates", "Coordinates are missing.");
      }
      BigDecimal[] pair = ProductLocation.parseCoordinates(coordinates, "location.coordinates");
      lat = pair[0];
      lng = pair[1];
    } else {
      lat = coordinate(latitude, decimalSeparator, "location.latitude", "Latitude");
      lng = coordinate(longitude, decimalSeparator, "location.longitude", "Longitude");
    }
    return new ProductLocation(name, lat, lng);
  }

  private static BigDecimal coordinate(
      String text, char decimalSeparator, String field, String label) {
    String number = CellParser.number(text, decimalSeparator);
    if (!COORDINATE.matcher(number).matches()) {
      throw new ProductRuleViolation(
          field,
          text.isEmpty()
              ? label + " is missing."
              : label + " " + CellParser.shorten(text) + " is not a number like 7.290572.");
    }
    return new BigDecimal(number);
  }

  private static final Pattern COORDINATE = Pattern.compile("-?\\d{1,3}(\\.\\d{1,15})?");

  private @Nullable Category targetCategory(ImportJob job) {
    UUID id = job.targetCategoryId();
    return id == null
        ? null
        : categoryRepository.findByIdAndSupplierId(id, job.supplierId()).orElseThrow();
  }

  /**
   * The row's field values: the product's current values, with every mapped cell read and checked
   * against the row's category. An empty cell clears a value. A new product needs every required
   * field; an existing one can't have a required field cleared. A cell for a field the category
   * doesn't have is skipped (category column imports).
   */
  private static RowValues values(
      CsvReader.Row row,
      List<FieldColumn> fields,
      List<FieldDefinition> template,
      ProductAttributes current,
      boolean isNew,
      char decimalSeparator) {
    if (fields.isEmpty()) {
      return new RowValues(current, 0);
    }
    Map<String, FieldDefinition> byKey = new HashMap<>();
    template.forEach(f -> byKey.put(f.key(), f));
    Map<String, @Nullable Object> raw = new LinkedHashMap<>(current.toApi());
    List<FieldDefinition> mapped = new ArrayList<>();
    int skipped = 0;
    for (FieldColumn column : fields) {
      String text = cell(row, column.column());
      FieldDefinition field = byKey.get(column.key());
      if (field == null) {
        if (!text.isBlank()) {
          skipped++;
        }
        continue;
      }
      raw.put(field.key(), ImportCells.raw(field, text, decimalSeparator));
      mapped.add(field);
    }
    ProductAttributes checked = ProductAttributes.check(raw, template, isNew);
    for (FieldDefinition field : mapped) {
      if (field.required() && checked.get(field.key()) == null) {
        throw new ProductRuleViolation(
            "attributes." + field.key(), field.label() + " is required.");
      }
    }
    return new RowValues(checked, skipped);
  }

  private @Nullable Category category(
      ImportJob job, @Nullable String name, Map<String, Category> resolved) {
    if (name == null) {
      return null;
    }
    String cacheKey = name.toLowerCase(Locale.ROOT);
    Category known = resolved.get(cacheKey);
    if (known == null) {
      known = categories.resolve(job.supplierId(), name);
      if (known != null) {
        resolved.put(cacheKey, known);
      }
    }
    return known;
  }

  private Map<String, Product> existingProducts(
      ImportJob job, ColumnMapping mapping, List<CsvReader.Row> rows) {
    List<String> skus =
        rows.stream()
            .map(row -> cell(row, mapping.sku()).strip().toLowerCase(Locale.ROOT))
            .filter(sku -> !sku.isEmpty())
            .distinct()
            .toList();
    Map<String, Product> bySku = new HashMap<>();
    if (!skus.isEmpty()) {
      for (Product p : products.findBySkus(job.supplierId(), skus)) {
        bySku.put(p.sku().toLowerCase(Locale.ROOT), p);
      }
    }
    return bySku;
  }

  /** Mapped columns replace values; unmapped fields keep the product's current value. */
  private static ProductDetails details(
      CsvReader.Row row,
      ColumnMapping mapping,
      char decimalSeparator,
      CurrencyCode currency,
      @Nullable Product current) {
    Money price =
        new Money(CellParser.price(cell(row, mapping.price()), decimalSeparator), currency);
    int stock =
        mapping.stockQty() != null
            ? CellParser.stock(cell(row, mapping.stockQty()), decimalSeparator)
            : current != null ? current.stockQty() : 0;
    Integer minimum =
        mapping.minOrderQty() != null
            ? CellParser.minOrderQty(cell(row, mapping.minOrderQty()), decimalSeparator)
            : current != null ? current.minOrderQty() : null;
    return new ProductDetails(
        cell(row, mapping.sku()),
        cell(row, mapping.name()),
        optional(row, mapping.description(), current == null ? null : current.description()),
        optional(row, mapping.category(), current == null ? null : current.category()),
        optional(row, mapping.unit(), current == null ? null : current.unit()),
        price,
        stock,
        minimum,
        optional(row, mapping.variantGroup(), current == null ? null : current.variantGroup()));
  }

  private static @Nullable String optional(
      CsvReader.Row row, @Nullable Integer column, @Nullable String currentValue) {
    return column == null ? currentValue : cell(row, column);
  }

  /** A missing cell (short row) reads as empty. */
  private static String cell(CsvReader.Row row, @Nullable Integer column) {
    return column == null || column >= row.values().size() ? "" : row.values().get(column);
  }

  private static String raw(ImportJob job, CsvReader.Row row) {
    return ErrorReport.toCsvLine(row.values(), job.delimiter());
  }
}
