package com.agentshelf.chat.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProductMarksTest {

  /** Every way to cut the text into pieces gives the same result. */
  @ParameterizedTest
  @ValueSource(ints = {1, 2, 3, 5, 100})
  void takesMarksOutWhereverTheTextIsCut(int size) {
    String text = "Take the copper pipe [p2], or the steel one [p1]. See [note] and [p2].";
    ProductMarks marks = new ProductMarks();
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < text.length(); i += size) {
      out.append(marks.add(text.substring(i, Math.min(text.length(), i + size)), 2));
    }
    out.append(marks.rest());

    assertThat(out).hasToString("Take the copper pipe, or the steel one. See [note] and.");
    assertThat(marks.shown()).containsExactly(2, 1);
  }

  @Test
  void aProductThatWasNotFoundIsNotShown() {
    ProductMarks marks = new ProductMarks();

    assertThat(marks.add("Buy [p0] [p3] [p9999] [p1]!", 2)).isEqualTo("Buy!");
    assertThat(marks.shown()).containsExactly(1);
  }

  @Test
  void showsOnlyTheFirstFew() {
    ProductMarks marks = new ProductMarks();
    marks.add("[p1][p2][p3][p4][p5][p6][p7][p8]", 8);

    assertThat(marks.shown()).containsExactly(1, 2, 3, 4, 5, 6);
  }

  @Test
  void textThatOnlyLooksLikeAMarkIsKept() {
    ProductMarks marks = new ProductMarks();

    assertThat(marks.add("a [", 1)).isEqualTo("a");
    assertThat(marks.add("p", 1)).isEmpty();
    assertThat(marks.rest()).isEqualTo(" [p");
  }
}
