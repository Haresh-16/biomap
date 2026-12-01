package com.biomap.api.billing;

import com.biomap.api.common.ApiException;
import com.biomap.api.project.ProjectMemberRepository;
import com.biomap.api.project.ProjectRepository;
import com.biomap.api.survey.SurveyRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * The paywall. Every limit check lives here and is enforced server-side;
 * the frontend only mirrors these to show upgrade prompts early.
 * A project's limits come from its OWNER's plan, so collaborators on a paid project get paid features there.
 */
@Service
public class EntitlementService {
    private final SubscriptionRepository subscriptions;
    private final ProjectRepository projects;
    private final ProjectMemberRepository members;
    private final SurveyRepository surveys;
    private final Clock clock;

    public EntitlementService(SubscriptionRepository subscriptions, ProjectRepository projects,
                              ProjectMemberRepository members, SurveyRepository surveys, Clock clock) {
        this.subscriptions = subscriptions;
        this.projects = projects;
        this.members = members;
        this.surveys = surveys;
        this.clock = clock;
    }

    public record Usage(long projects, long processingJobsThisMonth) {}

    public Plan planOf(UUID userId) {
        Instant now = clock.instant();
        return subscriptions.findById(userId)
                .filter(s -> s.grantsPaidPlan(now))
                .map(Subscription::getPlan)
                .orElse(Plan.FREE);
    }

    public Usage usageOf(UUID userId) {
        return new Usage(projects.countByOwnerId(userId), surveys.countJobsForOwnerSince(userId, startOfMonth()));
    }

    public void checkCanCreateProject(UUID ownerId) {
        Plan plan = planOf(ownerId);
        if (projects.countByOwnerId(ownerId) >= plan.limits().maxProjects()) {
            throw ApiException.paymentRequired("Your " + plan + " plan allows " + plan.limits().maxProjects() + " projects");
        }
    }

    public void checkCanAddCollaborator(UUID projectId, UUID ownerId) {
        Plan plan = planOf(ownerId);
        if (members.countCollaborators(projectId) >= plan.limits().maxCollaboratorsPerProject()) {
            throw ApiException.paymentRequired(plan == Plan.FREE
                    ? "Sharing projects with collaborators needs the PRO plan"
                    : "Collaborator limit reached for this project");
        }
    }

    public void checkModel3d(UUID ownerId) {
        if (!planOf(ownerId).limits().model3d()) {
            throw ApiException.paymentRequired("3D models need the PRO plan");
        }
    }

    public void checkImageCount(UUID ownerId, int totalImages) {
        Plan plan = planOf(ownerId);
        if (totalImages > plan.limits().maxImagesPerSurvey()) {
            throw ApiException.paymentRequired("Your " + plan + " plan allows " + plan.limits().maxImagesPerSurvey()
                    + " images per survey (this one would have " + totalImages + ")");
        }
    }

    public void checkCanQueueJob(UUID ownerId) {
        Plan plan = planOf(ownerId);
        long used = surveys.countJobsForOwnerSince(ownerId, startOfMonth());
        if (used >= plan.limits().processingJobsPerMonth()) {
            throw ApiException.paymentRequired("Monthly processing limit reached (" + used + "/"
                    + plan.limits().processingJobsPerMonth() + " on " + plan + ")");
        }
    }

    private Instant startOfMonth() {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        return today.withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC);
    }
}
