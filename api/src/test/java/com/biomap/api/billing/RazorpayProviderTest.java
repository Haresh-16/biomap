package com.biomap.api.billing;

import com.biomap.api.common.ApiException;
import com.biomap.api.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RazorpayProviderTest {
    private final RazorpayProvider provider = new RazorpayProvider(new AppProperties(
            List.of(), null, null, null, null, null,
            new AppProperties.Billing("razorpay",
                    new AppProperties.Billing.Razorpay("rzp_test_key", "key_secret", "hook_secret", "plan_123"))),
            new ObjectMapper());

    @Test
    void verifiesCheckoutSignature() {
        String sig = RazorpayProvider.hmacHex("key_secret", "pay_1|sub_1");
        assertThat(provider.verifyCheckout(Map.of(
                "razorpay_payment_id", "pay_1", "razorpay_subscription_id", "sub_1", "razorpay_signature", sig))).isTrue();
        assertThat(provider.verifyCheckout(Map.of(
                "razorpay_payment_id", "pay_1", "razorpay_subscription_id", "sub_2", "razorpay_signature", sig))).isFalse();
    }

    @Test
    void parsesSignedWebhook() {
        String body = """
                {"event":"subscription.charged","payload":{"subscription":{"entity":
                {"id":"sub_9","status":"active","current_end":1767225600,"paid_count":2}}}}""";
        var e = provider.parseWebhook(body, Map.of(
                "x-razorpay-signature", RazorpayProvider.hmacHex("hook_secret", body),
                "x-razorpay-event-id", "evt_1"));
        assertThat(e.providerSubscriptionId()).isEqualTo("sub_9");
        assertThat(e.status()).isEqualTo(Subscription.Status.ACTIVE);
        assertThat(e.periodEnd().getEpochSecond()).isEqualTo(1767225600L);
        assertThat(e.eventId()).isEqualTo("evt_1");
    }

    @Test
    void rejectsForgedWebhook() {
        assertThatThrownBy(() -> provider.parseWebhook("{}", Map.of("x-razorpay-signature", "deadbeef")))
                .isInstanceOf(ApiException.class);
    }
}
