package com.agentshelf.catalog.internal.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Excel cells shown as dates become ISO dates when a workbook is converted (ADR 0024). */
class XlsxDatesTest {

  private static String csv(String sheetData) {
    return new String(
        XlsxReader.toCsv(TestXlsx.workbookWithFormats(sheetData)), StandardCharsets.UTF_8);
  }

  @Test
  void dateCellsBecomeIsoDatesAndOtherNumbersStayNumbers() {
    String sheet =
        "<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>sold</t></is></c></row>"
            // 45747 is 2025-03-31 in Excel's day count.
            + "<row r=\"2\"><c r=\"A2\" s=\"1\"><v>45747</v></c><c r=\"B2\" s=\"2\"><v>45658</v></c>"
            + "<c r=\"C2\" s=\"3\"><v>45747</v></c><c r=\"D2\" s=\"4\"><v>0.5</v></c>"
            + "<c r=\"E2\"><v>12.5</v></c></row>";

    String converted = csv(sheet);

    assertThat(converted).contains("2025-03-31,2025-01-01,45747,0.5,12.5");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "14|m/d/yyyy|true",
        "|dd/mm/yyyy|true",
        "|[$-409]d-mmm-yy;@|true",
        "|yyyy\\-mm\\-dd|true",
        "|#,##0.00|false",
        "|0.00%|false",
        "|h:mm|false",
        "|\"Day\" 0|false",
        "|General|false",
        "||false"
      })
  void recognisesDateFormats(Integer id, String format, boolean date) {
    assertThat(XlsxReader.isDateFormat(id, format)).as(format).isEqualTo(date);
  }
}
