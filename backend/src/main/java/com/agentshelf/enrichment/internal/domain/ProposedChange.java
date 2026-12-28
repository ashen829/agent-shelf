package com.agentshelf.enrichment.internal.domain;

/**
 * One change exactly as the AI model proposed it. Untrusted: it only becomes a suggestion after
 * {@link SuggestionRules#check} accepts it.
 *
 * @param field a product field ("name"), or a custom field's key when {@code customField} is true
 */
public record ProposedChange(
    String field, boolean customField, String value, String reason, double confidence) {

  /** A change to one of the product's own fields. */
  public ProposedChange(String field, String value, String reason, double confidence) {
    this(field, false, value, reason, confidence);
  }

  /** A value for an empty custom field. */
  public static ProposedChange forCustomField(
      String key, String value, String reason, double confidence) {
    return new ProposedChange(key, true, value, reason, confidence);
  }
}
