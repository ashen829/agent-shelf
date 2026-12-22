package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.importing.ImportService;
import com.agentshelf.catalog.internal.web.ImportFieldDtos.FieldColumnDto;
import com.agentshelf.catalog.internal.web.ImportFieldDtos.NewFieldDto;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

record StartImportRequest(
    @NotNull @Valid ColumnMappingDto mapping,
    @NotNull
        @Pattern(regexp = "[.,]", message = "must be . or ,")
        @Schema(
            allowableValues = {".", ","},
            example = ".")
        String decimalSeparator,
    @Schema(description = "Archive active products whose SKU is not in the file")
        boolean completeCatalog,
    @Schema(
            nullable = true,
            description =
                "One category for every row (found or created by name), instead of a category"
                    + " column. Required for new fields.")
        @Nullable
        @Size(max = 100)
        String category,
    @Schema(nullable = true, description = "Columns that fill existing fields")
        @Nullable
        @Size(max = 50)
        List<@Valid @NotNull FieldColumnDto> fields,
    @Schema(nullable = true, description = "Columns that become new fields of the category")
        @Nullable
        @Size(max = 50)
        List<@Valid @NotNull NewFieldDto> newFields) {

  ImportService.FieldMapping fieldMapping() {
    return new ImportService.FieldMapping(
        category,
        fields == null ? List.of() : fields.stream().map(FieldColumnDto::toDomain).toList(),
        newFields == null ? List.of() : newFields.stream().map(NewFieldDto::toDomain).toList());
  }
}
