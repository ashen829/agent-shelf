package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.FieldColumn;
import com.agentshelf.catalog.internal.domain.NewField;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Field columns of an import (ADR 0024). */
final class ImportFieldDtos {

  private ImportFieldDtos() {}

  /** A column that fills an existing field. */
  record FieldColumnDto(
      @NotNull @Min(0) @Schema(description = "0-based column index in the file") Integer column,
      @NotBlank @Size(max = 40) String key) {

    FieldColumn toDomain() {
      return new FieldColumn(column, key);
    }
  }

  /** A column that becomes a new field of the import's category. */
  record NewFieldDto(
      @NotNull @Min(0) @Schema(description = "0-based column index in the file") Integer column,
      @NotNull @Valid CategoryFieldDto field) {

    NewField toDomain() {
      return new NewField(column, field.toDefinition());
    }
  }
}
