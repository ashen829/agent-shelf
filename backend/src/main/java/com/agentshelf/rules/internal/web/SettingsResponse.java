package com.agentshelf.rules.internal.web;

import com.agentshelf.rules.RuleSet;
import com.agentshelf.rules.internal.application.SettingsView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The supplier's order rules. */
record SettingsResponse(
    @Schema(nullable = true, description = "Null: no minimum") @Nullable MoneyResponse minimumOrder,
    @Schema(nullable = true, description = "In percent; null: no limit", example = "20")
        @Nullable String maxDiscountPercent,
    int quoteExpiryDays,
    @Schema(description = "Empty: delivers anywhere") List<String> deliveryAreas,
    @Schema(example = "LKR") String currency,
    @Schema(nullable = true, description = "Null when the rules were never saved")
        @Nullable Long version,
    @Schema(
            description =
                "Products with a quantity price deeper than the maximum discount; they sell at the"
                    + " limit instead")
        int productsLimitedByMaxDiscount) {

  static SettingsResponse from(SettingsView view) {
    RuleSet rules = view.rules();
    return new SettingsResponse(
        rules.minimumOrder() == null ? null : MoneyResponse.from(rules.minimumOrder()),
        rules.maxDiscountPercent() == null ? null : rules.maxDiscountPercent().toPlainString(),
        rules.quoteExpiryDays(),
        rules.deliveryAreas(),
        view.currency().value(),
        view.version(),
        view.productsLimited());
  }
}
