package com.biomap.api.survey;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface SurveyRepository extends JpaRepository<Survey, UUID> {
    List<Survey> findByProjectIdOrderByCapturedOnDescCreatedAtDesc(UUID projectId);

    /** Processing jobs billed to an owner: every queue action in any project they own. */
    @Query(value = """
            select count(*) from survey s join project p on p.id = s.project_id
            where p.owner_id = ?1 and s.queued_at >= ?2
            """, nativeQuery = true)
    long countJobsForOwnerSince(UUID ownerId, Instant since);
}
