package com.biomap.api.billing;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "webhook_event")
public class WebhookEvent {
    @Id
    private String id;

    @Column(nullable = false)
    private String provider;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected WebhookEvent() {}

    public WebhookEvent(String id, String provider) {
        this.id = id;
        this.provider = provider;
        this.receivedAt = Instant.now();
    }

    public String getId() { return id; }
}
