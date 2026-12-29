package com.agentshelf.catalog.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.agentshelf.catalog.MarketplaceMenuItem;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Suppliers place the same names differently; the menu still has two levels at most (ADR 0039). */
class MarketplaceMenuTest {

  private static MarketplaceMenuItem item(String name, @Nullable String parent) {
    return new MarketplaceMenuItem(name, parent, 1);
  }

  @Test
  void aParentIsNamedAsTheMenuNamesIt() {
    assertThat(
            MarketplaceBrowsing.inTwoLevels(
                List.of(item("Plumbing", null), item("Pipes", "PLUMBING"))))
        .containsExactly(item("Plumbing", null), item("Pipes", "Plumbing"));
  }

  @Test
  void aThirdLevelStandsAlone() {
    assertThat(
            MarketplaceBrowsing.inTwoLevels(
                List.of(item("Plumbing", null), item("Pipes", "Plumbing"), item("PVC", "Pipes"))))
        .containsExactly(item("Plumbing", null), item("Pipes", "Plumbing"), item("PVC", null));
  }

  @Test
  void twoThatAreUnderEachOtherAreBothOnTop() {
    assertThat(MarketplaceBrowsing.inTwoLevels(List.of(item("A", "B"), item("B", "A"))))
        .containsExactly(item("A", null), item("B", null));
  }

  @Test
  void aParentThatDidNotFitInTheMenuIsLeftOut() {
    assertThat(MarketplaceBrowsing.inTwoLevels(List.of(item("Pipes", "Plumbing"))))
        .containsExactly(item("Pipes", null));
  }
}
