package com.biomap.api.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String subject;

    @Column(nullable = false)
    private String email;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AppUser() {}

    public AppUser(String subject, String email) {
        this.id = UUID.randomUUID();
        this.subject = subject;
        this.email = email.toLowerCase();
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getSubject() { return subject; }
    public String getEmail() { return email; }
    public Instant getCreatedAt() { return createdAt; }
    public void setEmail(String email) { this.email = email.toLowerCase(); }
}
