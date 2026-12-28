package com.agentshelf.enrichment.internal.model;

import com.agentshelf.catalog.EmptyField;
import com.agentshelf.catalog.ProductSnapshot;
import com.agentshelf.enrichment.internal.domain.ProposedChange;
import com.agentshelf.enrichment.internal.domain.TokenUsage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Stand-in for Claude in the browser end-to-end tests: active only in the {@code e2e} profile,
 * never in staging or production. It answers at once and without any network call, with predictable
 * suggestions: an ALL CAPS name becomes "Sentence case", a missing category becomes "General", and
 * an empty choice field gets the choice that is written in the name. Batches live in memory, which
 * is fine for a single throwaway test instance.
 */
@Component
@Profile("e2e")
class E2eEnrichmentModel implements ProductEnrichmentModel {

  private final Map<String, BatchOutcome> batches = new ConcurrentHashMap<>();

  @Override
  public String modelName() {
    return "e2e-model";
  }

  @Override
  public String submit(List<ProductSnapshot> products, List<String> categories) {
    Map<UUID, List<ProposedChange>> proposals = new ConcurrentHashMap<>();
    for (ProductSnapshot product : products) {
      proposals.put(product.id(), propose(product));
    }
    String batchId = "e2e-" + UUID.randomUUID();
    batches.put(batchId, new BatchOutcome(proposals, 0, new TokenUsage(100, 20, 0, 0)));
    return batchId;
  }

  @Override
  public Optional<BatchOutcome> poll(String batchId) {
    return Optional.ofNullable(batches.get(batchId));
  }

  private static List<ProposedChange> propose(ProductSnapshot product) {
    List<ProposedChange> changes = new ArrayList<>();
    String name = product.name();
    String lower = name.toLowerCase(Locale.ROOT);
    String sentence = Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    if (name.equals(name.toUpperCase(Locale.ROOT)) && !name.equals(sentence)) {
      changes.add(new ProposedChange("name", sentence, "Fixed the letter case.", 0.9));
    }
    String category = product.category();
    if (category == null || category.isBlank()) {
      changes.add(new ProposedChange("category", "General", "Added a category.", 0.6));
    }
    for (EmptyField field : product.emptyFields()) {
      field.choices().stream()
          .filter(choice -> lower.contains(choice.toLowerCase(Locale.ROOT)))
          .findFirst()
          .ifPresent(choice ->
              changes.add(
                  ProposedChange.forCustomField(field.key(), choice, "It is in the name.", 0.8)));
    }
    return changes;
  }
}
