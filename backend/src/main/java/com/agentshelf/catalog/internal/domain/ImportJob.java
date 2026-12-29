package com.agentshelf.catalog.internal.domain;

import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.Ids;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;

/** One CSV import of one supplier: the file's shape, the column mapping, progress and result. */
@Entity
@Table(schema = "catalog", name = "import_job")
public class ImportJob {

  @Id private UUID id;
  private UUID supplierId;
  private String fileName;
  private char delimiter;
  private int rowsTotal;

  @Enumerated(EnumType.STRING)
  private ImportStatus status;

  private @Nullable Integer columnSku;
  private @Nullable Integer columnName;
  private @Nullable Integer columnDescription;
  private @Nullable Integer columnCategory;
  private @Nullable Integer columnUnit;
  private @Nullable Integer columnPrice;
  private @Nullable Integer columnStockQty;
  private @Nullable Integer columnMinOrderQty;
  private @Nullable Integer columnVariantGroup;
  private @Nullable Integer columnLocationName;
  private @Nullable Integer columnLatitude;
  private @Nullable Integer columnLongitude;
  private @Nullable Integer columnCoordinates;
  private @Nullable Character decimalSeparator;
  private @Nullable UUID targetCategoryId;

  /** Which column fills which field key (ADR 0024), as stored JSON; cast to jsonb on write. */
  @Column(name = "field_columns", columnDefinition = "jsonb")
  @ColumnTransformer(write = "?::jsonb")
  private String fieldColumnsJson = "[]";

  private int valuesSkipped;
  private boolean completeCatalog;

  private int rowsProcessed;
  private int rowsCreated;
  private int rowsUpdated;
  private int rowsUnchanged;
  private int rowsFailed;
  private int productsArchived;
  private @Nullable String failureMessage;
  private @Nullable Instant startedAt;
  private @Nullable Instant finishedAt;
  private Instant createdAt;
  private Instant updatedAt;
  @Version private @Nullable Long version;

  protected ImportJob() {}

  public ImportJob(UUID supplierId, String fileName, char delimiter, int rowsTotal, Instant now) {
    this.id = Ids.newId();
    this.supplierId = supplierId;
    this.fileName = fileName;
    this.delimiter = delimiter;
    this.rowsTotal = rowsTotal;
    this.status = ImportStatus.UPLOADED;
    this.createdAt = now;
    this.updatedAt = now;
  }

  /** The supplier matched the columns and pressed Import. */
  public void queue(ColumnMapping mapping, char decimalSeparator, boolean completeCatalog) {
    queue(mapping, decimalSeparator, completeCatalog, null, List.of());
  }

  /**
   * The supplier matched the columns, including field columns, and pressed Import. With a target
   * category every row goes into it; the category column must then not be mapped.
   */
  public void queue(
      ColumnMapping mapping,
      char decimalSeparator,
      boolean completeCatalog,
      @Nullable UUID targetCategory,
      List<FieldColumn> fields) {
    if (status != ImportStatus.UPLOADED) {
      throw new DomainException("This import has already been started.");
    }
    this.columnSku = mapping.sku();
    this.columnName = mapping.name();
    this.columnDescription = mapping.description();
    this.columnCategory = mapping.category();
    this.columnUnit = mapping.unit();
    this.columnPrice = mapping.price();
    this.columnStockQty = mapping.stockQty();
    this.columnMinOrderQty = mapping.minOrderQty();
    this.columnVariantGroup = mapping.variantGroup();
    this.columnLocationName = mapping.locationName();
    this.columnLatitude = mapping.latitude();
    this.columnLongitude = mapping.longitude();
    this.columnCoordinates = mapping.coordinates();
    this.decimalSeparator = decimalSeparator;
    this.completeCatalog = completeCatalog;
    this.targetCategoryId = targetCategory;
    this.fieldColumnsJson = fieldColumnsToJson(fields);
    this.status = ImportStatus.QUEUED;
  }

  /** Starts (or, after a crash, restarts) the run from the first row. */
  public void begin(Instant now) {
    status = ImportStatus.RUNNING;
    startedAt = now;
    rowsProcessed = 0;
    rowsCreated = 0;
    rowsUpdated = 0;
    rowsUnchanged = 0;
    rowsFailed = 0;
    productsArchived = 0;
    valuesSkipped = 0;
  }

  public void recordBatch(int processed, int created, int updated, int unchanged, int failed) {
    recordBatch(processed, created, updated, unchanged, failed, 0);
  }

  public void recordBatch(
      int processed, int created, int updated, int unchanged, int failed, int skipped) {
    valuesSkipped += skipped;
    rowsProcessed += processed;
    rowsCreated += created;
    rowsUpdated += updated;
    rowsUnchanged += unchanged;
    rowsFailed += failed;
  }

  public void recordArchived(int archived) {
    productsArchived = archived;
  }

  public void finish(Instant now) {
    status = rowsFailed > 0 ? ImportStatus.COMPLETED_WITH_ERRORS : ImportStatus.COMPLETED;
    finishedAt = now;
  }

  public void fail(String message, Instant now) {
    status = ImportStatus.FAILED;
    failureMessage = message.length() > 500 ? message.substring(0, 500) : message;
    finishedAt = now;
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public ColumnMapping mapping() {
    return new ColumnMapping(
        columnSku,
        columnName,
        columnDescription,
        columnCategory,
        columnUnit,
        columnPrice,
        columnStockQty,
        columnMinOrderQty,
        columnVariantGroup,
        columnLocationName,
        columnLatitude,
        columnLongitude,
        columnCoordinates);
  }

  public @Nullable UUID targetCategoryId() {
    return targetCategoryId;
  }

  public List<FieldColumn> fieldColumns() {
    JsonNode array = JSON.readTree(fieldColumnsJson);
    List<FieldColumn> fields = new ArrayList<>();
    array.forEach(item ->
        fields.add(new FieldColumn(item.path("column").asInt(), item.path("key").asString())));
    return List.copyOf(fields);
  }

  public int valuesSkipped() {
    return valuesSkipped;
  }

  private static String fieldColumnsToJson(List<FieldColumn> fields) {
    ArrayNode array = JsonNodeFactory.instance.arrayNode();
    fields.forEach(f -> array.addObject().put("column", f.column()).put("key", f.key()));
    return array.toString();
  }

  private static final JsonMapper JSON = JsonMapper.builder().build();

  public UUID id() {
    return id;
  }

  public UUID supplierId() {
    return supplierId;
  }

  public String fileName() {
    return fileName;
  }

  public char delimiter() {
    return delimiter;
  }

  public int rowsTotal() {
    return rowsTotal;
  }

  public ImportStatus status() {
    return status;
  }

  public char decimalSeparator() {
    return decimalSeparator == null ? '.' : decimalSeparator;
  }

  public boolean completeCatalog() {
    return completeCatalog;
  }

  public int rowsProcessed() {
    return rowsProcessed;
  }

  public int rowsCreated() {
    return rowsCreated;
  }

  public int rowsUpdated() {
    return rowsUpdated;
  }

  public int rowsUnchanged() {
    return rowsUnchanged;
  }

  public int rowsFailed() {
    return rowsFailed;
  }

  public int productsArchived() {
    return productsArchived;
  }

  public @Nullable String failureMessage() {
    return failureMessage;
  }

  public @Nullable Instant startedAt() {
    return startedAt;
  }

  public @Nullable Instant finishedAt() {
    return finishedAt;
  }

  public Instant createdAt() {
    return createdAt;
  }
}
