package com.agentshelf.catalog.internal.importing;

import com.agentshelf.catalog.internal.application.CategoryResolver;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.ColumnMapping;
import com.agentshelf.catalog.internal.domain.FieldColumn;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.ImportError;
import com.agentshelf.catalog.internal.domain.ImportJob;
import com.agentshelf.catalog.internal.domain.NewField;
import com.agentshelf.catalog.internal.persistence.CategoryRepository;
import com.agentshelf.catalog.internal.persistence.ImportErrorRepository;
import com.agentshelf.catalog.internal.persistence.ImportFileStore;
import com.agentshelf.catalog.internal.persistence.ImportJobRepository;
import com.agentshelf.identity.CurrentUser;
import com.agentshelf.shared.ConflictException;
import com.agentshelf.shared.DomainException;
import com.agentshelf.shared.NotFoundException;
import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * CSV and Excel import use cases for the signed-in supplier. The import itself runs in
 * ImportRunner.
 */
@Service
public class ImportService {

  static final String NOT_FOUND = "Import not found.";
  static final String ALREADY_RUNNING =
      "Another import is still running. Wait until it has finished, then start this one.";
  private static final int PREVIEW_ROWS = 5;

  private final ImportJobRepository jobs;
  private final ImportErrorRepository errors;
  private final ImportFileStore files;
  private final Scheduler scheduler;
  private final OneTimeTask<String> csvImportTask;
  private final CategoryResolver categories;
  private final CategoryRepository categoryRepository;

  ImportService(
      ImportJobRepository jobs,
      ImportErrorRepository errors,
      ImportFileStore files,
      Scheduler scheduler,
      OneTimeTask<String> csvImportTask,
      CategoryResolver categories,
      CategoryRepository categoryRepository) {
    this.jobs = jobs;
    this.errors = errors;
    this.files = files;
    this.scheduler = scheduler;
    this.csvImportTask = csvImportTask;
    this.categories = categories;
    this.categoryRepository = categoryRepository;
  }

  /**
   * The file's columns, its first rows, a suggested column mapping and, for each column, a
   * suggested field type (ADR 0024).
   */
  public record Preview(
      List<String> headers,
      List<CsvReader.Row> rows,
      int rowCount,
      ColumnMapping suggested,
      List<ColumnProfiler.ColumnProfile> columns) {}

  /** Where the custom field values come from (ADR 0024); empty when the file only has products. */
  public record FieldMapping(
      @Nullable String targetCategory, List<FieldColumn> fields, List<NewField> newFields) {

    public static final FieldMapping NONE = new FieldMapping(null, List.of(), List.of());

    public FieldMapping {
      fields = List.copyOf(fields);
      newFields = List.copyOf(newFields);
    }
  }

  /**
   * Checks and stores an upload. Only quick checks run here (type, encoding, size, row count); the
   * products are imported later, in the background. Excel files are stored as CSV made from their
   * first sheet, so the rest of the import is the same for both types.
   */
  @Transactional
  public ImportJob upload(CurrentUser user, String fileName, byte[] upload) {
    byte[] content;
    CsvReader.Summary summary;
    if (XlsxReader.isXlsx(upload)) {
      content = XlsxReader.toCsv(upload);
      summary = CsvReader.inspectConverted(content);
    } else if (XlsxReader.isOldOrProtectedExcel(upload)) {
      throw new InvalidImportFileException(XlsxReader.OLD_OR_PROTECTED);
    } else {
      content = upload;
      summary = CsvReader.inspect(content);
    }
    // Flush now: the file row below references the job row (foreign key).
    ImportJob job =
        jobs.saveAndFlush(
            new ImportJob(
                user.supplierId(),
                cleanFileName(fileName),
                summary.delimiter(),
                summary.rowCount(),
                Instant.now()));
    files.save(job.id(), user.supplierId(), content);
    return job;
  }

  @Transactional(readOnly = true)
  public Preview preview(CurrentUser user, UUID id) {
    ImportJob job = find(user, id);
    byte[] content = files.load(job.id(), user.supplierId());
    List<String> headers = CsvReader.headers(content, job.delimiter());
    return new Preview(
        headers,
        CsvReader.preview(content, job.delimiter(), PREVIEW_ROWS),
        job.rowsTotal(),
        HeaderMatcher.suggest(headers),
        ColumnProfiler.profile(content, job.delimiter()));
  }

  /** Saves the mapping and queues the background run. One active import per supplier. */
  @Transactional
  public ImportJob start(
      CurrentUser user,
      UUID id,
      ColumnMapping mapping,
      char decimalSeparator,
      boolean completeCatalog) {
    return start(user, id, mapping, decimalSeparator, completeCatalog, FieldMapping.NONE);
  }

  /**
   * Saves the mapping, including field columns, adds any new fields to the target category, and
   * queues the background run (ADR 0024). Everything is checked before anything is saved.
   */
  @Transactional
  public ImportJob start(
      CurrentUser user,
      UUID id,
      ColumnMapping mapping,
      char decimalSeparator,
      boolean completeCatalog,
      FieldMapping fieldMapping) {
    ImportJob job = find(user, id);
    if (decimalSeparator != '.' && decimalSeparator != ',') {
      throw new DomainException("The decimal separator must be . or ,");
    }
    byte[] content = files.load(job.id(), user.supplierId());
    int columnCount = CsvReader.headers(content, job.delimiter()).size();
    mapping.validate(columnCount);
    String targetName = fieldMapping.targetCategory();
    boolean oneCategory = targetName != null && !targetName.isBlank();
    if (oneCategory && mapping.category() != null) {
      throw new DomainException(
          "Choose either a category column or one category for every row, not both.", "category");
    }
    if (!oneCategory && !fieldMapping.newFields().isEmpty()) {
      throw new DomainException(
          "New fields need one category for every row. Choose a category, or map the columns to"
              + " fields your categories already have.",
          "newFields");
    }
    if (fieldMapping.fields().size() + fieldMapping.newFields().size() > Category.MAX_FIELDS) {
      throw new DomainException("Map at most 50 columns to fields.", "fields");
    }
    Set<Integer> used = new HashSet<>(mapping.columns());
    List<FieldColumn> fieldColumns = new ArrayList<>(fieldMapping.fields());
    fieldMapping
        .newFields()
        .forEach(n -> fieldColumns.add(new FieldColumn(n.column(), n.definition().key())));
    Set<String> keys = new HashSet<>();
    for (FieldColumn field : fieldColumns) {
      if (field.column() >= columnCount) {
        throw new DomainException("A chosen column doesn't exist in the file.", "fields");
      }
      if (!used.add(field.column())) {
        throw new DomainException("Each column can only be used for one field.", "fields");
      }
      if (!keys.add(field.key())) {
        throw new DomainException(
            "Two columns fill the field \"" + field.key() + "\". Choose one.", "fields");
      }
    }
    UUID targetId = null;
    if (oneCategory) {
      Category target = Objects.requireNonNull(categories.resolve(user.supplierId(), targetName));
      targetId = target.id();
      if (!fieldMapping.newFields().isEmpty()) {
        addFields(target, fieldMapping.newFields());
      }
      Set<String> known =
          target.fieldDefinitions().stream().map(FieldDefinition::key).collect(Collectors.toSet());
      requireKnown(fieldColumns, known, "Category \"" + target.name() + "\" has no field \"");
    } else {
      requireKnown(
          fieldColumns,
          Set.copyOf(categoryRepository.fieldKeys(user.supplierId())),
          "None of your categories has a field \"");
    }
    job.queue(mapping, decimalSeparator, completeCatalog, targetId, fieldColumns);
    try {
      jobs.saveAndFlush(job);
    } catch (DataIntegrityViolationException e) {
      if (String.valueOf(e.getMostSpecificCause().getMessage())
          .contains("import_job_one_active_uk")) {
        throw new ConflictException(ALREADY_RUNNING);
      }
      throw e;
    }
    // Same transaction: if this fails, the job stays UPLOADED.
    scheduler.scheduleIfNotExists(
        csvImportTask.instance(job.id().toString(), job.id().toString()), Instant.now());
    // The scheduler can only see the new task after commit. Without this nudge it would wait
    // for its next poll (up to 10 s) before starting the import.
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            scheduler.triggerCheckForDueExecutions();
          }
        });
    return job;
  }

  @Transactional(readOnly = true)
  public ImportJob get(CurrentUser user, UUID id) {
    return find(user, id);
  }

  @Transactional(readOnly = true)
  public Page<ImportJob> list(CurrentUser user, int page, int size) {
    return jobs.findBySupplierIdOrderByCreatedAtDesc(user.supplierId(), PageRequest.of(page, size));
  }

  @Transactional(readOnly = true)
  public Page<ImportError> errors(CurrentUser user, UUID id, int page, int size) {
    find(user, id);
    return errors.findByImportJobIdAndSupplierIdOrderByRowNumber(
        id, user.supplierId(), PageRequest.of(page, size));
  }

  /** The failed rows as a CSV file, to fix and upload again. */
  @Transactional(readOnly = true)
  public byte[] errorReport(CurrentUser user, UUID id) {
    ImportJob job = find(user, id);
    byte[] content = files.load(job.id(), user.supplierId());
    return ErrorReport.build(
        CsvReader.headers(content, job.delimiter()),
        job.delimiter(),
        errors.findAllByImportJobIdAndSupplierIdOrderByRowNumber(id, user.supplierId()));
  }

  /** New fields join the end of the template, under its usual rules (ADR 0020). */
  private void addFields(Category target, List<NewField> newFields) {
    List<FieldDefinition> definitions = new ArrayList<>(target.fieldDefinitions());
    for (NewField field : newFields) {
      FieldDefinition definition = field.definition();
      if (definitions.stream().anyMatch(d -> d.key().equals(definition.key()))) {
        throw new DomainException(
            "Category \""
                + target.name()
                + "\" already has a field \""
                + definition.key()
                + "\". Map the column to it instead.",
            "newFields");
      }
      definitions.add(definition);
    }
    target.edit(target.name(), definitions);
    categoryRepository.saveAndFlush(target);
  }

  private static void requireKnown(List<FieldColumn> fields, Set<String> known, String message) {
    for (FieldColumn field : fields) {
      if (!known.contains(field.key())) {
        throw new DomainException(message + field.key() + "\".", "fields");
      }
    }
  }

  private ImportJob find(CurrentUser user, UUID id) {
    return jobs.findByIdAndSupplierId(id, user.supplierId())
        .orElseThrow(() -> new NotFoundException(NOT_FOUND));
  }

  /** Only the name, never a path; at most 255 characters. Shown back, never used as a path. */
  static String cleanFileName(String fileName) {
    String name = fileName.replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1).strip();
    name = name.replaceAll("\\p{Cntrl}", "");
    if (name.isEmpty()) {
      name = "upload.csv";
    }
    return name.length() > 255 ? name.substring(0, 255) : name;
  }
}
