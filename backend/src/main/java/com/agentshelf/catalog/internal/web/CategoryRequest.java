package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.FieldDefinition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Creates or replaces a category: its name, its place and its whole template. */
record CategoryRequest(
    @NotBlank @Size(max = 100) String name,
    @Schema(
            nullable = true,
            description =
                "The top category of yours to put it under. Replaced on every save: leave out for"
                    + " none")
        @Nullable UUID parentId,
    @NotNull @Size(max = 50) List<@Valid @NotNull CategoryFieldDto> fields,
    @Schema(
            nullable = true,
            description = "Required when editing: the version you loaded, to detect lost updates")
        @Nullable Long version) {

  List<FieldDefinition> definitions() {
    return fields.stream().map(CategoryFieldDto::toDefinition).toList();
  }
}
