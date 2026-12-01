package com.biomap.api.billing;

import com.biomap.api.common.ApiException;
import com.biomap.api.user.AppUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class BillingService {
    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    private final PaymentProvider provider;
    private final SubscriptionRepository subscriptions;
    private final WebhookEventRepository events;
    private final EntitlementService entitlements;

    public BillingService(PaymentProvider provider, SubscriptionRepository subscriptions,
                          WebhookEventRepository events, EntitlementService entitlements) {
        this.provider = provider;
        this.subscriptions = subscriptions;
        this.events = events;
        this.entitlements = entitlements;
    }

    public record SubscriptionView(Plan effectivePlan, Plan plan, Subscription.Status status, Instant currentPeriodEnd, String provider) {}

    @Transactional(readOnly = true)
    public SubscriptionView current(UUID userId) {
        Plan effective = entitlements.planOf(userId);
        return subscriptions.findById(userId)
                .map(s -> new SubscriptionView(effective, s.getPlan(), s.getStatus(), s.getCurrentPeriodEnd(), s.getProvider()))
                .orElse(new SubscriptionView(effective, Plan.FREE, null, null, null));
    }

    @Transactional
    public PaymentProvider.Checkout checkout(AppUser user, Plan plan) {
        if (entitlements.planOf(user.getId()) == plan) throw ApiException.conflict("You are already on " + plan);
        PaymentProvider.Checkout c = provider.startCheckout(user.getId(), user.getEmail(), plan);
        Subscription s = subscriptions.findById(user.getId()).orElseGet(() -> new Subscription(user.getId(), plan, provider.name()));
        s.setPlan(plan);
        s.setProvider(provider.name());
        s.setProviderSubscriptionId(c.subscriptionId());
        s.setStatus(Subscription.Status.PENDING);
        s.setCurrentPeriodEnd(null);
        subscriptions.save(s);
        return c;
    }

    /** Optimistic activation from the signed checkout result; the webhook remains the source of truth. */
    @Transactional
    public SubscriptionView confirm(UUID userId, Map<String, String> payload) {
        if (!provider.verifyCheckout(payload)) throw ApiException.badRequest("Payment could not be verified");
        Subscription s = subscriptions.findById(userId)
                .filter(x -> payload.get("razorpay_subscription_id").equals(x.getProviderSubscriptionId()))
                .orElseThrow(() -> ApiException.notFound("Pending subscription"));
        if (s.getStatus() == Subscription.Status.PENDING) {
            s.setStatus(Subscription.Status.ACTIVE);
            if (s.getCurrentPeriodEnd() == null) {
                s.setCurrentPeriodEnd("dev".equals(provider.name())
                        ? DevPaymentProvider.devPeriodEnd()
                        : Instant.now().plus(32, ChronoUnit.DAYS)); // webhook overwrites with the exact date
            }
        }
        return current(userId);
    }

    @Transactional
    public SubscriptionView cancel(UUID userId) {
        Subscription s = subscriptions.findById(userId)
                .filter(x -> x.getStatus() == Subscription.Status.ACTIVE)
                .orElseThrow(() -> ApiException.notFound("Active subscription"));
        provider.cancel(s.getProviderSubscriptionId());
        s.setStatus(Subscription.Status.CANCELLED); // still PRO until currentPeriodEnd
        if (s.getCurrentPeriodEnd() == null) s.setCurrentPeriodEnd(Instant.now());
        return current(userId);
    }

    @Transactional
    public void handleWebhook(String rawBody, Map<String, String> headers) {
        PaymentProvider.Event e = provider.parseWebhook(rawBody, headers);
        if (e == null) return;
        if (events.existsById(e.eventId())) return; // retry of an event we already applied
        events.save(new WebhookEvent(e.eventId(), provider.name()));
        Optional<Subscription> sub = subscriptions.findByProviderSubscriptionId(e.providerSubscriptionId());
        if (sub.isEmpty()) {
            log.warn("Webhook for unknown subscription {}", e.providerSubscriptionId());
            return;
        }
        Subscription s = sub.get();
        s.setStatus(e.status());
        if (e.periodEnd() != null) s.setCurrentPeriodEnd(e.periodEnd());
        log.info("Subscription {} for user {} is now {}", e.providerSubscriptionId(), s.getUserId(), e.status());
    }
}
