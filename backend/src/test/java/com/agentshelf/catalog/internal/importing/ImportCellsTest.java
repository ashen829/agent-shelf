package com.agentshelf.catalog.internal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImportCellsTest {

  private static FieldDefinition field(FieldType type) {
    return new FieldDefinition(
        "f", "F", type, null, false, type.hasChoices() ? List.of("A", "B") : List.of());
  }

  @Test
  void anEmptyCellMeansNoValue() {
    for (FieldType type : FieldType.values()) {
      assertThat(ImportCells.raw(field(type), "   ", '.')).as(type.name()).isNull();
    }
  }

  @Test
  void numbersFollowTheFilesDecimalSeparator() {
    assertThat(ImportCells.raw(field(FieldType.NUMBER), "1.234,5", ',')).isEqualTo("1234.5");
    assertThat(ImportCells.raw(field(FieldType.NUMBER), "1,234.5", '.')).isEqualTo("1234.5");
    assertThat(ImportCells.raw(field(FieldType.NUMBER), "12 000", '.')).isEqualTo("12000");
  }

  @Test
  void yesNoAlsoReadsLettersAndDigits() {
    assertThat(ImportCells.raw(field(FieldType.YES_NO), "Y", '.')).isEqualTo("yes");
    assertThat(ImportCells.raw(field(FieldType.YES_NO), "0", '.')).isEqualTo("no");
    assertThat(ImportCells.raw(field(FieldType.YES_NO), "True", '.')).isEqualTo("True");
  }

  @Test
  void severalChoicesAreSeparatedBySemicolons() {
    assertThat(ImportCells.raw(field(FieldType.MULTI_CHOICE), " A ; B;; ", '.'))
        .isEqualTo(List.of("A", "B"));
    assertThat(ImportCells.raw(field(FieldType.MULTI_CHOICE), "A, B", '.'))
        .isEqualTo(List.of("A, B"));
  }

  @Test
  void otherTypesKeepTheTrimmedText() {
    assertThat(ImportCells.raw(field(FieldType.TEXT), "  Toyota ", '.')).isEqualTo("Toyota");
    assertThat(ImportCells.raw(field(FieldType.DATE), "2025-03-31", '.')).isEqualTo("2025-03-31");
  }
}
