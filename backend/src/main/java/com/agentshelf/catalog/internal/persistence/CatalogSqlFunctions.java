package com.agentshelf.catalog.internal.persistence;

import org.hibernate.boot.model.FunctionContributions;
import org.hibernate.boot.model.FunctionContributor;
import org.hibernate.type.BasicType;
import org.hibernate.type.StandardBasicTypes;

/**
 * PostgreSQL JSONB operators for queries on custom field values (ADR 0020). Written as operators,
 * not as the matching functions, because only the operator form ({@code @>}) can use the GIN index.
 * Registered through {@code META-INF/services/org.hibernate.boot.model.FunctionContributor}.
 */
public class CatalogSqlFunctions implements FunctionContributor {

  /** {@code attributes_contain(attributes, json)}: the values contain this JSON object. */
  public static final String CONTAIN = "attributes_contain";

  /** {@code attribute_text(attributes, key)}: a value as text, or null. */
  public static final String TEXT = "attribute_text";

  /** {@code attributes_match(attributes, path, variables)}: a SQL/JSON path condition holds. */
  public static final String MATCH = "attributes_match";

  @Override
  public void contributeFunctions(FunctionContributions contributions) {
    BasicType<Boolean> bool =
        contributions
            .getTypeConfiguration()
            .getBasicTypeRegistry()
            .resolve(StandardBasicTypes.BOOLEAN);
    BasicType<String> text =
        contributions
            .getTypeConfiguration()
            .getBasicTypeRegistry()
            .resolve(StandardBasicTypes.STRING);
    var registry = contributions.getFunctionRegistry();
    registry.registerPattern(CONTAIN, "(?1 @> cast(?2 as jsonb))", bool);
    registry.registerPattern(TEXT, "(?1 ->> cast(?2 as text))", text);
    registry.registerPattern(
        MATCH, "jsonb_path_exists(?1, cast(?2 as jsonpath), cast(?3 as jsonb))", bool);
  }
}
