package com.biomap.api.billing;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Payment gateway abstraction. Razorpay is the default (Stripe is invite-only for Indian businesses);
 * a Stripe implementation can be dropped in behind this interface without touching the rest of billing.
 */
public interface PaymentProvider {
    String name();

    /** Start a subscription; returns what the frontend needs to open the gateway's checkout. */
    Checkout startCheckout(UUID userId, String email, Plan plan);

    /** Verify the signed result the checkout widget hands back to the browser. */
    boolean verifyCheckout(Map<String, String> payload);

    /** Verify and parse a webhook. Returns null for events we don't act on. Throws on bad signature. */
    Event parseWebhook(String rawBody, Map<String, String> headers);

    void cancel(String providerSubscriptionId);

    record Checkout(String provider, String subscriptionId, Map<String, Object> clientConfig) {}

    record Event(String eventId, String providerSubscriptionId, Subscription.Status status, Instant periodEnd) {}
}
