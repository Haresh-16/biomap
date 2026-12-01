package com.biomap.api.annotation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface AnnotationRepository extends JpaRepository<Annotation, UUID> {
    List<Annotation> findBySurveyIdOrderByCreatedAt(UUID surveyId);

    List<Annotation> findBySurveyIdAndKindOrderByCreatedAt(UUID surveyId, Annotation.Kind kind);

    /** MAP annotations intersecting a lon/lat bounding box (uses the GIST index). */
    @Query(value = """
            select * from annotation
            where survey_id = ?1 and kind = 'MAP'
              and geom && ST_MakeEnvelope(?2, ?3, ?4, ?5, 4326)
            order by created_at
            """, nativeQuery = true)
    List<Annotation> findInBbox(UUID surveyId, double minLon, double minLat, double maxLon, double maxLat);

    /** Per-survey taxon tallies across a project: the monitoring time series. count defaults to 1 per annotation. */
    @Query(value = """
            select s.id as "surveyId", s.name as "surveyName",
                   to_char(s.captured_on, 'YYYY-MM-DD') as "capturedOn",
                   a.label as "label",
                   sum(coalesce((a.properties->>'count')::float8, 1)) as "total",
                   count(*) as "observations"
            from annotation a join survey s on s.id = a.survey_id
            where s.project_id = ?1
            group by s.id, s.name, s.captured_on, a.label
            order by s.captured_on nulls last, a.label
            """, nativeQuery = true)
    List<SpeciesTally> speciesSummary(UUID projectId);

    interface SpeciesTally {
        UUID getSurveyId();
        String getSurveyName();
        String getCapturedOn();
        String getLabel();
        Double getTotal();
        Long getObservations();
    }
}
