package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.importing.CsvReader;
import com.agentshelf.catalog.internal.importing.ImportService;
import java.util.List;

/** What the column-matching screen shows: headers, the first rows and a suggested mapping. */
record ImportPreviewResponse(
    List<String> headers,
    List<PreviewRow> rows,
    int rowCount,
    ColumnMappingDto suggestedMapping,
    List<ColumnProfileDto> columns) {

  record PreviewRow(long rowNumber, List<String> values) {}

  /**
   * One column as a field would see it (ADR 0024): a suggested type, the distinct values when they
   * are few and short enough to be choices (else empty), and how many rows have a value.
   */
  record ColumnProfileDto(
      int index, String header, FieldType suggestedType, List<String> choices, int filled) {}

  static ImportPreviewResponse from(ImportService.Preview preview) {
    return new ImportPreviewResponse(
        preview.headers(),
        preview.rows().stream().map(ImportPreviewResponse::row).toList(),
        preview.rowCount(),
        ColumnMappingDto.from(preview.suggested()),
        preview.columns().stream()
            .map(c ->
                new ColumnProfileDto(
                    c.index(), c.header(), c.suggestedType(), c.choices(), c.filled()))
            .toList());
  }

  private static PreviewRow row(CsvReader.Row row) {
    return new PreviewRow(
        row.rowNumber(),
        row.values().stream().map(v -> v.length() > 100 ? v.substring(0, 100) + "…" : v).toList());
  }
}
