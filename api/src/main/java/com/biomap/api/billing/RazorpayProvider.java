package com.biomap.api.billing;

import com.biomap.api.common.ApiException;
import com.biomap.api.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/**
 * Razorpay Subscriptions over its REST API (no SDK needed).
 * Setup: create a monthly Plan in the Razorpay dashboard, put its id in RAZORPAY_PLAN_ID_PRO,
 * and add a webhook to https://<your-domain>/api/billing/webhook/razorpay for
 * subscription.activated, subscription.charged, subscription.cancelled, subscription.halted, subscription.completed.
 */
@Component
@ConditionalOnProperty(name = "app.billing.provider", havingValue = "razorpay", matchIfMissing = true)
public class RazorpayProvider implements PaymentProvider {
    private static final String API = "https://api.razorpay.com/v1";

    private final AppProperties.Billing.Razorpay cfg;
    private final ObjectMapper json;
    private final RestClient http;

    public RazorpayProvider(AppProperties props, ObjectMapper json) {
        this.cfg = props.billing().razorpay();
        this.json = json;
        String basic = Base64.getEncoder().encodeToString(
                (nz(cfg.keyId()) + ":" + nz(cfg.keySecret())).getBytes(StandardCharsets.UTF_8));
        this.http = RestClient.builder().baseUrl(API).defaultHeader("Authorization", "Basic " + basic).build();
    }

    @Override public String name() { return "razorpay"; }

    @Override
    public Checkout startCheckout(UUID userId, String email, Plan plan) {
        if (plan != Plan.PRO) throw ApiException.badRequest("Only PRO is purchasable");
        requireConfigured();
        Map<String, Object> body = Map.of(
                "plan_id", cfg.planIdPro(),
                "total_count", 120,            // up to 10 years of monthly renewals
                "customer_notify", 1,
                "notes", Map.of("user_id", userId.toString(), "email", email));
        JsonNode res = http.post().uri("/subscriptions").contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().body(JsonNode.class);
        String subId = res.path("id").asText(null);
        if (subId == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "gateway", "Razorpay did not return a subscription");
        return new Checkout(name(), subId, Map.of(
                "key", cfg.keyId(),
                "subscription_id", subId,
                "name", "BioMap PRO",
                "prefill", Map.of("email", email)));
    }

    /** Checkout handler returns razorpay_payment_id, razorpay_subscription_id, razorpay_signature. */
    @Override
    public boolean verifyCheckout(Map<String, String> p) {
        String paymentId = p.get("razorpay_payment_id");
        String subId = p.get("razorpay_subscription_id");
        String signature = p.get("razorpay_signature");
        if (paymentId == null || subId == null || signature == null) return false;
        return constantTimeEquals(hmacHex(cfg.keySecret(), paymentId + "|" + subId), signature);
    }

    @Override
    public Event parseWebhook(String rawBody, Map<String, String> headers) {
        String signature = headers.get("x-razorpay-signature");
        if (signature == null || !constantTimeEquals(hmacHex(cfg.webhookSecret(), rawBody), signature)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "bad_signature", "Invalid webhook signature");
        }
        try {
            JsonNode root = json.readTree(rawBody);
            String event = root.path("event").asText("");
            JsonNode sub = root.path("payload").path("subscription").path("entity");
            String subId = sub.path("id").asText(null);
            if (subId == null) return null;
            Subscription.Status status = switch (event) {
                case "subscription.activated", "subscription.charged", "subscription.resumed" -> Subscription.Status.ACTIVE;
                case "subscription.cancelled", "subscription.completed" -> Subscription.Status.CANCELLED;
                case "subscription.halted", "subscription.paused" -> Subscription.Status.HALTED;
                default -> null;
            };
            if (status == null) return null;
            Instant periodEnd = sub.hasNonNull("current_end") ? Instant.ofEpochSecond(sub.get("current_end").asLong()) : null;
            String eventId = headers.getOrDefault("x-razorpay-event-id", event + ":" + subId + ":" + sub.path("paid_count").asText());
            return new Event(eventId, subId, status, periodEnd);
        } catch (java.io.IOException e) {
            throw ApiException.badRequest("Malformed webhook body");
        }
    }

    @Override
    public void cancel(String providerSubscriptionId) {
        requireConfigured();
        http.post().uri("/subscriptions/{id}/cancel", providerSubscriptionId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("cancel_at_cycle_end", 1)) // keep PRO until the paid month ends
                .retrieve().toBodilessEntity();
    }

    private void requireConfigured() {
        if (blank(cfg.keyId()) || blank(cfg.keySecret()) || blank(cfg.planIdPro())) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "billing_unconfigured", "Billing is not configured yet");
        }
    }

    static String hmacHex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(nz(secret).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String nz(String s) { return s == null ? "" : s; }
}
