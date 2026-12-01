package com.biomap.api.billing;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

/** Local development only: "checkout" succeeds instantly so the paywall can be exercised without a gateway. */
@Component
@ConditionalOnProperty(name = "app.billing.provider", havingValue = "dev")
public class DevPaymentProvider implements PaymentProvider {
    @Override public String name() { return "dev"; }

    @Override
    public Checkout startCheckout(UUID userId, String email, Plan plan) {
        String id = "dev_sub_" + UUID.randomUUID();
        return new Checkout(name(), id, Map.of("subscription_id", id));
    }

    @Override
    public boolean verifyCheckout(Map<String, String> payload) {
        return payload.getOrDefault("razorpay_subscription_id", "").startsWith("dev_sub_");
    }

    @Override
    public Event parseWebhook(String rawBody, Map<String, String> headers) {
        return null;
    }

    @Override
    public void cancel(String providerSubscriptionId) {}

    /** Period end used when the dev checkout is confirmed. */
    static Instant devPeriodEnd() {
        return Instant.now().plus(30, ChronoUnit.DAYS);
    }
}
