package com.agentshelf.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.agentshelf.identity.internal.domain.AccountKind;
import com.agentshelf.identity.internal.persistence.TermsAcceptances;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TermsTest {

  private static Terms buyerTerms(String url, String version) {
    return new Terms(mock(TermsAcceptances.class), "", "", url, version);
  }

  @Test
  void aTextIsItsAddressAndItsVersion() {
    Terms terms = buyerTerms("https://example.com/terms", "2027-02-01");

    assertThat(terms.current(AccountKind.BUYER))
        .isEqualTo(new Terms.Text("https://example.com/terms", "2027-02-01"));
    assertThat(terms.current(AccountKind.SUPPLIER)).isNull();
  }

  @ParameterizedTest
  @CsvSource({
    "https://example.com/terms, ''",
    "'', 2027-02-01",
    "https://example.com/terms, version 1",
    "http://example.com/terms, 2027-02-01",
    "javascript:alert(1), 2027-02-01"
  })
  void aHalfSetOrMistypedTextStopsTheStart(String url, String version) {
    assertThatThrownBy(() -> buyerTerms(url, version))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("agentshelf.site.buyer-terms");
  }
}
