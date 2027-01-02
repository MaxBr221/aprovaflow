package com.aprovaflow.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class StripePropertiesTest {

    @Test
    void resolvesMonthlyAndAnnualPriceIdsWithLegacyFallbackAndFailsClosedWhenMissing() {
        StripeProperties splitPrices = new StripeProperties(
                "sk_test",
                "whsec_test",
                "",
                "price_monthly_123",
                "price_annual_123",
                "https://api.stripe.com",
                "http://localhost:5173/planos?checkout=success",
                "http://localhost:5173/planos?checkout=cancel",
                "http://localhost:5173/planos",
                300L);

        assertThat(splitPrices.isCheckoutConfigured()).isTrue();
        assertThat(splitPrices.resolvePriceId(BillingCycle.MONTHLY)).isEqualTo("price_monthly_123");
        assertThat(splitPrices.resolvePriceId(BillingCycle.ANNUAL)).isEqualTo("price_annual_123");
        assertThat(splitPrices.resolvePriceId(null)).isEqualTo("price_annual_123");

        StripeProperties legacySinglePrice = new StripeProperties(
                "sk_test",
                "whsec_test",
                "price_legacy_123",
                "",
                "",
                "",
                "",
                "",
                "",
                0L);

        assertThat(legacySinglePrice.resolvePriceId(BillingCycle.MONTHLY)).isEqualTo("price_legacy_123");
        assertThat(legacySinglePrice.resolvePriceId(BillingCycle.ANNUAL)).isEqualTo("price_legacy_123");
        assertThat(legacySinglePrice.portalReturnUrl()).isEqualTo("http://localhost:5173/planos");

        StripeProperties annualOnly = new StripeProperties(
                "sk_test",
                "whsec_test",
                "",
                "",
                "price_annual_only",
                "",
                "",
                "",
                "",
                300L);

        assertThat(annualOnly.resolvePriceId(BillingCycle.ANNUAL)).isEqualTo("price_annual_only");
        assertThatThrownBy(() -> annualOnly.resolvePriceId(BillingCycle.MONTHLY))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("mensal");
    }
}
