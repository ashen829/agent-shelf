package com.agentshelf.catalog.internal.application;

import com.agentshelf.catalog.internal.domain.FieldDefinition;
import com.agentshelf.catalog.internal.domain.FieldType;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * The starter templates shipped with the application (ADR 0020): one JSON file each. They are read
 * and checked with the same rules as a supplier's own fields when the application starts, so a
 * broken file stops the start instead of a supplier's click. A supplier copies a template; there is
 * no link back to it.
 */
@Component
public class CategoryTemplates {

  private static final String PATTERN = "classpath:catalog/category-templates/*.json";

  /** A starter template: an ID for the dashboard, a name, a short description and its fields. */
  public record Template(
      String id, String name, String description, List<FieldDefinition> fields) {}

  private record RawField(
      String key,
      String label,
      FieldType type,
      @Nullable String unit,
      boolean required,
      @Nullable List<String> choices) {}

  private record RawTemplate(String id, String name, String description, List<RawField> fields) {}

  private final List<Template> templates;

  CategoryTemplates() {
    this.templates = load();
  }

  public List<Template> all() {
    return templates;
  }

  public Optional<Template> find(String id) {
    return templates.stream().filter(t -> t.id().equals(id)).findFirst();
  }

  private static List<Template> load() {
    JsonMapper mapper = JsonMapper.builder().build();
    List<Template> loaded = new ArrayList<>();
    try {
      for (Resource resource : new PathMatchingResourcePatternResolver().getResources(PATTERN)) {
        try (InputStream in = resource.getInputStream()) {
          RawTemplate raw = mapper.readValue(in, RawTemplate.class);
          List<FieldDefinition> fields =
              raw.fields().stream()
                  .map(f ->
                      new FieldDefinition(
                          f.key(),
                          f.label(),
                          f.type(),
                          f.unit(),
                          f.required(),
                          f.choices() == null ? List.of() : f.choices(),
                          // Ours, so known to be harmless: public from the start (ADR 0027).
                          true))
                  .toList();
          loaded.add(new Template(raw.id(), raw.name(), raw.description(), fields));
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Can't read the category templates", e);
    }
    loaded.sort(Comparator.comparing(Template::name));
    return List.copyOf(loaded);
  }
}
