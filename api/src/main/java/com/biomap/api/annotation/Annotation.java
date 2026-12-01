package com.biomap.api.annotation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A biodiversity observation drawn on survey imagery.
 * MAP: GeoJSON geometry (EPSG:4326) on the orthomosaic; the DB derives a PostGIS geom for spatial queries.
 * MODEL: a point in the 3D model's own coordinate space.
 */
@Entity
@Table(name = "annotation")
public class Annotation {
    public enum Kind { MAP, MODEL }

    @Id
    private UUID id;

    @Column(name = "survey_id", nullable = false)
    private UUID surveyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> geometry;

    @Column(nullable = false)
    private String label;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> properties = new HashMap<>();

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Annotation() {}

    public Annotation(UUID surveyId, Kind kind, Map<String, Object> geometry, String label,
                      Map<String, Object> properties, UUID createdBy) {
        this.id = UUID.randomUUID();
        this.surveyId = surveyId;
        this.kind = kind;
        this.geometry = geometry;
        this.label = label;
        this.properties = properties == null ? new HashMap<>() : new HashMap<>(properties);
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public UUID getId() { return id; }
    public UUID getSurveyId() { return surveyId; }
    public Kind getKind() { return kind; }
    public Map<String, Object> getGeometry() { return geometry; }
    public String getLabel() { return label; }
    public Map<String, Object> getProperties() { return properties; }
    public UUID getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setGeometry(Map<String, Object> geometry) { this.geometry = geometry; this.updatedAt = Instant.now(); }
    public void setLabel(String label) { this.label = label; this.updatedAt = Instant.now(); }
    public void setProperties(Map<String, Object> p) { this.properties = new HashMap<>(p); this.updatedAt = Instant.now(); }
}
