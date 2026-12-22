package com.agentshelf.catalog.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agentshelf.shared.DomainException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CategoryTest {

  private static final UUID SUPPLIER = UUID.randomUUID();

  private static FieldDefinition field(String key) {
    return new FieldDefinition(key, key.toUpperCase(), FieldType.TEXT, null, false, List.of());
  }

  private static Category category(String name, FieldDefinition... fields) {
    return new Category(SUPPLIER, name, List.of(fields), Instant.now());
  }

  @Test
  void keepsTheFieldsInTheOrderGiven() {
    Category category = category("Vehicles", field("make"), field("model"), field("year"));

    assertThat(category.fieldDefinitions())
        .extracting(FieldDefinition::key)
        .containsExactly("make", "model", "year");
  }

  @Test
  void trimsTheNameAndRequiresOneToHundredCharacters() {
    assertThat(category("  Pipes ").name()).isEqualTo("Pipes");
    assertThatThrownBy(() -> category(" ")).isInstanceOf(DomainException.class);
    assertThatThrownBy(() -> category("x".repeat(101))).isInstanceOf(DomainException.class);
  }

  @Test
  void allowsFiftyFieldsButNotMore() {
    List<FieldDefinition> fifty = IntStream.range(0, 50).mapToObj(i -> field("f" + i)).toList();
    assertThat(new Category(SUPPLIER, "Big", fifty, Instant.now()).fieldDefinitions()).hasSize(50);

    List<FieldDefinition> fiftyOne = IntStream.range(0, 51).mapToObj(i -> field("f" + i)).toList();
    assertThatThrownBy(() -> new Category(SUPPLIER, "Too big", fiftyOne, Instant.now()))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("50");
  }

  @Test
  void refusesTheSameKeyTwice() {
    assertThatThrownBy(() -> category("Pipes", field("size"), field("size")))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("size");
  }

  @Test
  void editingMatchesFieldsByKeyKeepingTheirRows() {
    Category category = category("Vehicles", field("make"), field("model"));
    List<UUID> before = category.fieldIds();

    category.edit(
        "Cars",
        List.of(
            field("model"),
            new FieldDefinition("make", "Brand", FieldType.TEXT, null, true, List.of()),
            field("year")));

    assertThat(category.name()).isEqualTo("Cars");
    assertThat(category.fieldDefinitions())
        .extracting(FieldDefinition::key)
        .containsExactly("model", "make", "year");
    FieldDefinition make = category.fieldDefinitions().get(1);
    assertThat(make.label()).isEqualTo("Brand");
    assertThat(make.required()).isTrue();
    // "make" and "model" are the same rows as before; only "year" is new.
    assertThat(category.fieldIds()).contains(before.get(0), before.get(1)).hasSize(3);
  }

  @Test
  void editingCanRemoveFields() {
    Category category = category("Vehicles", field("make"), field("model"));

    category.edit("Vehicles", List.of(field("make")));

    assertThat(category.fieldDefinitions())
        .extracting(FieldDefinition::key)
        .containsExactly("make");
  }

  @Test
  void aFailedEditLeavesTheCategoryUnchanged() {
    Category category = category("Vehicles", field("make"));

    assertThatThrownBy(() -> category.edit("Cars", List.of(field("a"), field("a"))))
        .isInstanceOf(DomainException.class);

    assertThat(category.name()).isEqualTo("Vehicles");
    assertThat(category.fieldDefinitions())
        .extracting(FieldDefinition::key)
        .containsExactly("make");
  }
}
