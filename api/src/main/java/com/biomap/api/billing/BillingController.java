package com.biomap.api.billing;

import com.biomap.api.user.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
public class BillingController {
    private final BillingService billing;
    private final CurrentUserService currentUser;

    public BillingController(BillingService billing, CurrentUserService currentUser) {
        this.billing = billing;
        this.currentUser = currentUser;
    }

    public record PlanView(Plan plan, Plan.Limits limits) {}

    public record CheckoutRequest(@NotNull Plan plan) {}

    @GetMapping("/api/plans")
    public List<PlanView> plans() {
        return Arrays.stream(Plan.values()).map(p -> new PlanView(p, p.limits())).toList();
    }

    @GetMapping("/api/billing/subscription")
    public BillingService.SubscriptionView subscription() {
        return billing.current(currentUser.require().getId());
    }

    @PostMapping("/api/billing/checkout")
    public PaymentProvider.Checkout checkout(@Valid @RequestBody CheckoutRequest req) {
        return billing.checkout(currentUser.require(), req.plan());
    }

    @PostMapping("/api/billing/confirm")
    public BillingService.SubscriptionView confirm(@RequestBody Map<String, String> payload) {
        return billing.confirm(currentUser.require().getId(), payload);
    }

    @PostMapping("/api/billing/cancel")
    public BillingService.SubscriptionView cancel() {
        return billing.cancel(currentUser.require().getId());
    }

    /** Raw body is required: the signature is computed over the exact bytes Razorpay sent. */
    @PostMapping("/api/billing/webhook/razorpay")
    @ResponseStatus(HttpStatus.OK)
    public void webhook(@RequestBody String rawBody, @RequestHeader HttpHeaders headers) {
        Map<String, String> h = new HashMap<>();
        headers.forEach((k, v) -> { if (!v.isEmpty()) h.put(k.toLowerCase(Locale.ROOT), v.get(0)); });
        billing.handleWebhook(rawBody, h);
    }
}
