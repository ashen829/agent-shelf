package com.agentshelf.catalog.internal.persistence;

import org.hibernate.boot.model.FunctionContributions;
import org.hibernate.boot.model.FunctionContributor;
import org.hibernate.type.BasicType;
import org.hibernate.type.StandardBasicTypes;

/**
 * PostgreSQL JSONB operators for queries on custom field values (ADR 0020), and PostGIS distance
 * functions (ADR 0022). The JSONB ones are written as operators, not as the matching functions,
 * because only the operator form ({@code @>}) can use the GIN index. Registered through {@code
 * META-INF/services/org.hibernate.boot.model.FunctionContributor}.
 */
public class CatalogSqlFunctions implements FunctionContributor {

  /** {@code attributes_contain(attributes, json)}: the values contain this JSON object. */
  public static final String CONTAIN = "attributes_contain";

  /** {@code attribute_text(attributes, key)}: a value as text, or null. */
  public static final String TEXT = "attribute_text";

  /** {@code attributes_match(attributes, path, variables)}: a SQL/JSON path condition holds. */
  public static final String MATCH = "attributes_match";

  /** {@code location_within(location, lng, lat, metres)}: uses the GiST index (ADR 0022). */
  public static final String WITHIN = "location_within";

  /** {@code location_distance(location, lng, lat)}: metres on the earth's surface. */
  public static final String DISTANCE = "location_distance";

  private static final String POINT =
      "cast(ST_SetSRID(ST_MakePoint(cast(?2 as float8), cast(?3 as float8)), 4326) as geography)";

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
    BasicType<Double> number =
        contributions
            .getTypeConfiguration()
            .getBasicTypeRegistry()
            .resolve(StandardBasicTypes.DOUBLE);
    var registry = contributions.getFunctionRegistry();
    registry.registerPattern(CONTAIN, "(?1 @> cast(?2 as jsonb))", bool);
    registry.registerPattern(TEXT, "(?1 ->> cast(?2 as text))", text);
    registry.registerPattern(
        MATCH, "jsonb_path_exists(?1, cast(?2 as jsonpath), cast(?3 as jsonb))", bool);
    registry.registerPattern(WITHIN, "ST_DWithin(?1, " + POINT + ", cast(?4 as float8))", bool);
    registry.registerPattern(DISTANCE, "ST_Distance(?1, " + POINT + ")", number);
  }
}
