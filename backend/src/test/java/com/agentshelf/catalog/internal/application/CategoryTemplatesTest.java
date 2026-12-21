package com.agentshelf.catalog.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.internal.application.CategoryTemplates.Template;
import com.agentshelf.catalog.internal.domain.Category;
import com.agentshelf.catalog.internal.domain.FieldDefinition;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The starter templates are data files: this proves every one of them is a valid category. */
class CategoryTemplatesTest {

  private final CategoryTemplates templates = new CategoryTemplates();

  @Test
  void shipsTheSevenStarterTemplates() {
    assertThat(templates.all())
        .extracting(Template::id)
        .containsExactlyInAnyOrder(
            "vehicles",
            "groceries",
            "electronics",
            "furniture",
            "spare-parts",
            "school-items",
            "rooms");
  }

  @Test
  void everyTemplateMakesAValidCategory() {
    for (Template template : templates.all()) {
      Category category =
          new Category(UUID.randomUUID(), template.name(), template.fields(), Instant.now());

      assertThat(category.fieldDefinitions()).as(template.id()).isNotEmpty();
      assertThat(template.description()).as(template.id()).isNotBlank();
    }
  }

  @Test
  void isSortedByNameAndFindsById() {
    assertThat(templates.all()).extracting(Template::name).isSorted();
    assertThat(templates.find("vehicles")).isPresent();
    assertThat(templates.find("nope")).isEmpty();
  }

  @Test
  void vehiclesHaveTheFieldsABuyerWouldFilterBy() {
    Template vehicles = templates.find("vehicles").orElseThrow();

    assertThat(vehicles.fields())
        .extracting(FieldDefinition::key)
        .contains("make", "model", "year", "mileage", "fuel_type", "transmission");
  }
}
