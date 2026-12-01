package com.biomap.api.survey;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One drone flight over a site, and everything derived from it. */
@Entity
@Table(name = "survey")
public class Survey {
    public enum Status { CREATED, QUEUED, PROCESSING, COMPLETED, FAILED }

    @Id
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(nullable = false)
    private String name;

    @Column(name = "captured_on")
    private LocalDate capturedOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private int progress;

    @Column(name = "image_count", nullable = false)
    private int imageCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> options = new HashMap<>();

    private String error;

    @Column(name = "orthophoto_key")
    private String orthophotoKey;

    @Column(name = "model_key")
    private String modelKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<Double> bounds;

    @Column(name = "odm_task_id")
    private String odmTaskId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "queued_at")
    private Instant queuedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Survey() {}

    public Survey(UUID projectId, String name, LocalDate capturedOn, Map<String, Object> options, UUID createdBy) {
        this.id = UUID.randomUUID();
        this.projectId = projectId;
        this.name = name;
        this.capturedOn = capturedOn;
        this.options = options == null ? new HashMap<>() : new HashMap<>(options);
        this.createdBy = createdBy;
        this.status = Status.CREATED;
        this.createdAt = Instant.now();
    }

    /** Reprocessing is allowed after a failure or to regenerate outputs; not while a job is in flight. */
    public boolean canQueue() {
        return status == Status.CREATED || status == Status.FAILED || status == Status.COMPLETED;
    }

    public boolean wants3d() {
        return Boolean.TRUE.equals(options.get("model3d"));
    }

    public UUID getId() { return id; }
    public UUID getProjectId() { return projectId; }
    public String getName() { return name; }
    public LocalDate getCapturedOn() { return capturedOn; }
    public Status getStatus() { return status; }
    public int getProgress() { return progress; }
    public int getImageCount() { return imageCount; }
    public Map<String, Object> getOptions() { return options; }
    public String getError() { return error; }
    public String getOrthophotoKey() { return orthophotoKey; }
    public String getModelKey() { return modelKey; }
    public List<Double> getBounds() { return bounds; }
    public String getOdmTaskId() { return odmTaskId; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getQueuedAt() { return queuedAt; }
    public Instant getCompletedAt() { return completedAt; }

    public void setName(String name) { this.name = name; }
    public void setCapturedOn(LocalDate capturedOn) { this.capturedOn = capturedOn; }
    public void setStatus(Status status) { this.status = status; }
    public void setProgress(int progress) { this.progress = Math.max(0, Math.min(100, progress)); }
    public void setImageCount(int imageCount) { this.imageCount = imageCount; }
    public void setOptions(Map<String, Object> options) { this.options = new HashMap<>(options); }
    public void setError(String error) { this.error = error; }
    public void setOrthophotoKey(String key) { this.orthophotoKey = key; }
    public void setModelKey(String key) { this.modelKey = key; }
    public void setBounds(List<Double> bounds) { this.bounds = bounds; }
    public void setOdmTaskId(String odmTaskId) { this.odmTaskId = odmTaskId; }
    public void setQueuedAt(Instant queuedAt) { this.queuedAt = queuedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
