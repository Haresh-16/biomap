package com.biomap.api.billing;

import com.biomap.api.common.ApiException;
import com.biomap.api.project.ProjectMemberRepository;
import com.biomap.api.project.ProjectRepository;
import com.biomap.api.survey.SurveyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EntitlementServiceTest {
    private final Instant now = Instant.parse("2026-12-15T10:00:00Z");
    private final UUID user = UUID.randomUUID();
    private SubscriptionRepository subs;
    private ProjectRepository projects;
    private SurveyRepository surveys;
    private EntitlementService svc;

    @BeforeEach
    void setUp() {
        subs = mock(SubscriptionRepository.class);
        projects = mock(ProjectRepository.class);
        surveys = mock(SurveyRepository.class);
        svc = new EntitlementService(subs, projects, mock(ProjectMemberRepository.class), surveys,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private Subscription sub(Subscription.Status status, Instant end) {
        var s = new Subscription(user, Plan.PRO, "razorpay");
        s.setStatus(status);
        s.setCurrentPeriodEnd(end);
        return s;
    }

    @Test
    void noSubscriptionMeansFree() {
        when(subs.findById(user)).thenReturn(Optional.empty());
        assertThat(svc.planOf(user)).isEqualTo(Plan.FREE);
    }

    @Test
    void activeSubscriptionInPeriodIsPro() {
        when(subs.findById(user)).thenReturn(Optional.of(sub(Subscription.Status.ACTIVE, now.plus(5, ChronoUnit.DAYS))));
        assertThat(svc.planOf(user)).isEqualTo(Plan.PRO);
    }

    @Test
    void cancelledKeepsProUntilPeriodEnd() {
        when(subs.findById(user)).thenReturn(Optional.of(sub(Subscription.Status.CANCELLED, now.plus(1, ChronoUnit.DAYS))));
        assertThat(svc.planOf(user)).isEqualTo(Plan.PRO);
        when(subs.findById(user)).thenReturn(Optional.of(sub(Subscription.Status.CANCELLED, now.minus(1, ChronoUnit.DAYS))));
        assertThat(svc.planOf(user)).isEqualTo(Plan.FREE);
    }

    @Test
    void pendingOrHaltedIsFree() {
        when(subs.findById(user)).thenReturn(Optional.of(sub(Subscription.Status.PENDING, null)));
        assertThat(svc.planOf(user)).isEqualTo(Plan.FREE);
        when(subs.findById(user)).thenReturn(Optional.of(sub(Subscription.Status.HALTED, now.plus(3, ChronoUnit.DAYS))));
        assertThat(svc.planOf(user)).isEqualTo(Plan.FREE);
    }

    @Test
    void freePlanBlocks3dAndThirdProject() {
        when(subs.findById(user)).thenReturn(Optional.empty());
        when(projects.countByOwnerId(user)).thenReturn(2L);
        assertThatThrownBy(() -> svc.checkModel3d(user)).isInstanceOf(ApiException.class)
                .hasMessageContaining("PRO");
        assertThatThrownBy(() -> svc.checkCanCreateProject(user)).isInstanceOf(ApiException.class);
    }

    @Test
    void monthlyJobLimitCountsFromStartOfUtcMonth() {
        when(subs.findById(user)).thenReturn(Optional.empty());
        Instant monthStart = Instant.parse("2026-12-01T00:00:00Z");
        when(surveys.countJobsForOwnerSince(eq(user), eq(monthStart))).thenReturn(1L);
        svc.checkCanQueueJob(user); // 1 of 2 used: allowed
        when(surveys.countJobsForOwnerSince(eq(user), any())).thenReturn(2L);
        assertThatThrownBy(() -> svc.checkCanQueueJob(user)).isInstanceOf(ApiException.class);
    }

    @Test
    void imageCapFollowsPlan() {
        when(subs.findById(user)).thenReturn(Optional.empty());
        svc.checkImageCount(user, 40);
        assertThatThrownBy(() -> svc.checkImageCount(user, 41)).isInstanceOf(ApiException.class);
    }
}
