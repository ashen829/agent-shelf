package com.agentshelf.catalog.internal.web;

import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A field of a category template, in requests and responses. */
record CategoryFieldDto(
    @NotBlank
        @Size(max = 40)
        @Schema(
            description =
                "Lower-case letters, digits and underscores, starting with a letter. Never changes.",
            example = "fuel_type")
        String key,
    @NotBlank @Size(max = 100) String label,
    @NotNull FieldType type,
    @Schema(nullable = true, description = "Number fields only, for example km")
        @Nullable
        @Size(max = 30)
        String unit,
    @Schema(
            nullable = true,
            defaultValue = "false",
            description = "A product must fill a required field")
        @Nullable Boolean required,
    @Schema(nullable = true, description = "Choice fields only: 1 to 100 choices")
        @Nullable
        @Size(max = 100)
        List<@NotBlank @Size(max = 100) String> choices,
    @Schema(
            nullable = true,
            defaultValue = "false",
            description =
                "Whether buyers in the marketplace see this field and can filter by it. Your own"
                    + " agent keys always see it")
        @Nullable Boolean marketplaceVisible) {

  static CategoryFieldDto from(FieldDefinition definition) {
    return new CategoryFieldDto(
        definition.key(),
        definition.label(),
        definition.type(),
        definition.unit(),
        definition.required(),
        definition.choices().isEmpty() ? null : definition.choices(),
        definition.marketplaceVisible());
  }

  FieldDefinition toDefinition() {
    return new FieldDefinition(
        key,
        label,
        type,
        unit,
        Boolean.TRUE.equals(required),
        choices == null ? List.of() : choices,
        Boolean.TRUE.equals(marketplaceVisible));
  }
}
