package com.biomap.api.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "subscription")
public class Subscription {
    public enum Status { PENDING, ACTIVE, CANCELLED, HALTED }

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Plan plan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private String provider;

    @Column(name = "provider_subscription_id", unique = true)
    private String providerSubscriptionId;

    @Column(name = "current_period_end")
    private Instant currentPeriodEnd;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Subscription() {}

    public Subscription(UUID userId, Plan plan, String provider) {
        this.userId = userId;
        this.plan = plan;
        this.provider = provider;
        this.status = Status.PENDING;
        this.updatedAt = Instant.now();
    }

    /** Paid features stay on until the paid period ends, even after cancelling. */
    public boolean grantsPaidPlan(Instant now) {
        boolean inPeriod = currentPeriodEnd == null || currentPeriodEnd.isAfter(now);
        return switch (status) {
            case ACTIVE -> inPeriod;
            case CANCELLED -> currentPeriodEnd != null && currentPeriodEnd.isAfter(now);
            default -> false;
        };
    }

    public UUID getUserId() { return userId; }
    public Plan getPlan() { return plan; }
    public Status getStatus() { return status; }
    public String getProvider() { return provider; }
    public String getProviderSubscriptionId() { return providerSubscriptionId; }
    public Instant getCurrentPeriodEnd() { return currentPeriodEnd; }

    public void setPlan(Plan plan) { this.plan = plan; touch(); }
    public void setStatus(Status status) { this.status = status; touch(); }
    public void setProvider(String provider) { this.provider = provider; touch(); }
    public void setProviderSubscriptionId(String id) { this.providerSubscriptionId = id; touch(); }
    public void setCurrentPeriodEnd(Instant end) { this.currentPeriodEnd = end; touch(); }

    private void touch() { this.updatedAt = Instant.now(); }
}
