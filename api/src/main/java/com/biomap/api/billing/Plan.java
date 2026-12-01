package com.biomap.api.billing;

/**
 * Plan limits. The image cap tracks what the processing node can handle:
 * ODM needs ~4 GB RAM for 40 images and ~16 GB for 250, and the free-tier worker
 * (m7i-flex.large) has 8 GB. Raise PRO's cap when you move to a bigger node.
 */
public enum Plan {
    FREE(new Limits(2, 2, 40, false, 0, 0)),
    PRO(new Limits(25, 30, 100, true, 10, 999));

    public record Limits(
            int maxProjects,
            int processingJobsPerMonth,
            int maxImagesPerSurvey,
            boolean model3d,
            int maxCollaboratorsPerProject,
            int priceInrPerMonth) {}

    private final Limits limits;

    Plan(Limits limits) { this.limits = limits; }

    public Limits limits() { return limits; }
}
