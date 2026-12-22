package com.agentshelf.catalog.internal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.internal.domain.FieldType;
import com.agentshelf.catalog.internal.importing.ColumnProfiler.ColumnProfile;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ColumnProfilerTest {

  private static List<ColumnProfile> profile(String csv) {
    return ColumnProfiler.profile(csv.getBytes(StandardCharsets.UTF_8), ',');
  }

  private static FieldType type(String header, String... values) {
    StringBuilder csv = new StringBuilder(header).append('\n');
    for (String value : values) {
      csv.append('"').append(value.replace("\"", "\"\"")).append("\"\n");
    }
    return profile(csv.toString()).get(0).suggestedType();
  }

  @Test
  void numbersWithAPointOrACommaAreNumbers() {
    assertThat(type("year", "2018", "2021", "", "1999")).isEqualTo(FieldType.NUMBER);
    assertThat(type("weight", "12.5", "1,234.75", "-3")).isEqualTo(FieldType.NUMBER);
    assertThat(type("weight", "12,5", "1.234,75")).isEqualTo(FieldType.NUMBER);
  }

  @Test
  void aLeadingZeroMeansTextBecauseItIsACode() {
    assertThat(type("postcode", "01234", "10500", "20000")).isEqualTo(FieldType.TEXT);
  }

  @Test
  void yesNoNeedsAtLeastOneWord() {
    assertThat(type("automatic", "Yes", "no", "Y", "1")).isEqualTo(FieldType.YES_NO);
    assertThat(type("flag", "1", "0", "1")).isEqualTo(FieldType.NUMBER);
  }

  @Test
  void isoDatesAreDates() {
    assertThat(type("sold", "2025-03-31", "2024-01-01")).isEqualTo(FieldType.DATE);
    assertThat(type("sold", "31/03/2025", "01/01/2024")).isEqualTo(FieldType.TEXT);
  }

  @Test
  void aFewRepeatedValuesAreChoicesInOrderOfFirstAppearance() {
    List<ColumnProfile> columns = profile("fuel\nPetrol\nDiesel\nPetrol\nHybrid\nDiesel\nPetrol\n");

    assertThat(columns.get(0).suggestedType()).isEqualTo(FieldType.CHOICE);
    assertThat(columns.get(0).choices()).containsExactly("Petrol", "Diesel", "Hybrid");
    assertThat(columns.get(0).filled()).isEqualTo(6);
  }

  @Test
  void mostlyUniqueValuesAreText() {
    assertThat(type("model", "Yaris", "Civic", "Golf", "Corolla")).isEqualTo(FieldType.TEXT);
  }

  @Test
  void longValuesAreLongText() {
    assertThat(type("notes", "short", "x".repeat(501))).isEqualTo(FieldType.LONG_TEXT);
  }

  @Test
  void anEmptyColumnIsText() {
    List<ColumnProfile> columns = profile("sku,empty\nA,\nB,\n");

    assertThat(columns.get(1).suggestedType()).isEqualTo(FieldType.TEXT);
    assertThat(columns.get(1).filled()).isZero();
    assertThat(columns.get(0).header()).isEqualTo("sku");
  }

  @Test
  void tooManyOrTooLongValuesOfferNoChoices() {
    StringBuilder many = new StringBuilder("code\n");
    for (int i = 0; i < 101; i++) {
      many.append("C").append(i).append('\n').append("C").append(i).append('\n');
    }
    assertThat(profile(many.toString()).get(0).choices()).isEmpty();
    assertThat(profile("x\n" + "a".repeat(101) + "\nb\nb\n").get(0).choices()).isEmpty();
    assertThat(profile("x\na\nb\na\n").get(0).choices()).containsExactly("a", "b");
  }
}
