package com.biomap.api.annotation;

import com.biomap.api.common.ApiException;
import com.biomap.api.project.ProjectAccessService;
import com.biomap.api.project.ProjectRole;
import com.biomap.api.survey.Survey;
import com.biomap.api.survey.SurveyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AnnotationService {
    private final AnnotationRepository annotations;
    private final SurveyRepository surveys;
    private final ProjectAccessService access;

    public AnnotationService(AnnotationRepository annotations, SurveyRepository surveys, ProjectAccessService access) {
        this.annotations = annotations;
        this.surveys = surveys;
        this.access = access;
    }

    public record Input(Annotation.Kind kind, Map<String, Object> geometry, String label, Map<String, Object> properties) {}

    public record View(UUID id, UUID surveyId, Annotation.Kind kind, Map<String, Object> geometry, String label,
                       Map<String, Object> properties, UUID createdBy, Instant createdAt, Instant updatedAt) {}

    @Transactional(readOnly = true)
    public List<View> list(UUID surveyId, UUID userId, Annotation.Kind kind, double[] bbox) {
        requireSurveyRole(surveyId, userId, ProjectRole.VIEWER);
        List<Annotation> rows;
        if (bbox != null) rows = annotations.findInBbox(surveyId, bbox[0], bbox[1], bbox[2], bbox[3]);
        else if (kind != null) rows = annotations.findBySurveyIdAndKindOrderByCreatedAt(surveyId, kind);
        else rows = annotations.findBySurveyIdOrderByCreatedAt(surveyId);
        return rows.stream().map(AnnotationService::view).toList();
    }

    @Transactional
    public View create(UUID surveyId, UUID userId, Input in) {
        Survey s = requireSurveyRole(surveyId, userId, ProjectRole.EDITOR);
        if (s.getStatus() != Survey.Status.COMPLETED) {
            throw ApiException.conflict("Annotate after processing has completed");
        }
        if (in.kind() == Annotation.Kind.MODEL && s.getModelKey() == null) {
            throw ApiException.badRequest("This survey has no 3D model");
        }
        GeometryValidator.validate(in.kind(), in.geometry());
        validateProperties(in.properties());
        var a = new Annotation(surveyId, in.kind(), in.geometry(), in.label().trim(), in.properties(), userId);
        return view(annotations.saveAndFlush(a));
    }

    /** Editors can change their own annotations; owners can change anyone's. */
    @Transactional
    public View update(UUID annotationId, UUID userId, Input in) {
        Annotation a = load(annotationId);
        ProjectRole role = requireSurveyRoleReturning(a.getSurveyId(), userId, ProjectRole.EDITOR);
        requireAuthorOrOwner(a, userId, role);
        if (in.geometry() != null) {
            GeometryValidator.validate(a.getKind(), in.geometry());
            a.setGeometry(in.geometry());
        }
        if (in.label() != null && !in.label().isBlank()) a.setLabel(in.label().trim());
        if (in.properties() != null) {
            validateProperties(in.properties());
            a.setProperties(in.properties());
        }
        return view(annotations.saveAndFlush(a));
    }

    @Transactional
    public void delete(UUID annotationId, UUID userId) {
        Annotation a = load(annotationId);
        ProjectRole role = requireSurveyRoleReturning(a.getSurveyId(), userId, ProjectRole.EDITOR);
        requireAuthorOrOwner(a, userId, role);
        annotations.delete(a);
    }

    /** GeoJSON FeatureCollection of MAP annotations, ready for QGIS / GBIF pipelines. */
    @Transactional(readOnly = true)
    public Map<String, Object> exportGeoJson(UUID surveyId, UUID userId) {
        Survey s = requireSurveyRole(surveyId, userId, ProjectRole.VIEWER);
        List<Map<String, Object>> features = annotations
                .findBySurveyIdAndKindOrderByCreatedAt(surveyId, Annotation.Kind.MAP).stream()
                .map(a -> {
                    Map<String, Object> props = new LinkedHashMap<>(a.getProperties());
                    props.put("id", a.getId());
                    props.put("label", a.getLabel());
                    props.put("survey", s.getName());
                    props.put("capturedOn", s.getCapturedOn());
                    props.put("createdAt", a.getCreatedAt());
                    Map<String, Object> f = new LinkedHashMap<>();
                    f.put("type", "Feature");
                    f.put("geometry", a.getGeometry());
                    f.put("properties", props);
                    return f;
                }).toList();
        return Map.of("type", "FeatureCollection", "features", features);
    }

    @Transactional(readOnly = true)
    public List<AnnotationRepository.SpeciesTally> speciesSummary(UUID projectId, UUID userId) {
        access.require(projectId, userId, ProjectRole.VIEWER);
        return annotations.speciesSummary(projectId);
    }

    private Survey requireSurveyRole(UUID surveyId, UUID userId, ProjectRole min) {
        Survey s = surveys.findById(surveyId).orElseThrow(() -> ApiException.notFound("Survey"));
        access.require(s.getProjectId(), userId, min);
        return s;
    }

    private ProjectRole requireSurveyRoleReturning(UUID surveyId, UUID userId, ProjectRole min) {
        Survey s = surveys.findById(surveyId).orElseThrow(() -> ApiException.notFound("Survey"));
        return access.require(s.getProjectId(), userId, min);
    }

    private static void requireAuthorOrOwner(Annotation a, UUID userId, ProjectRole role) {
        if (role != ProjectRole.OWNER && !a.getCreatedBy().equals(userId)) {
            throw ApiException.forbidden("Only the author or the project owner can change this annotation");
        }
    }

    private static void validateProperties(Map<String, Object> props) {
        if (props == null) return;
        if (props.size() > 50) throw ApiException.badRequest("Too many properties");
        Object count = props.get("count");
        if (count != null && !(count instanceof Number n && n.doubleValue() >= 0 && Double.isFinite(n.doubleValue()))) {
            throw ApiException.badRequest("count must be a non-negative number");
        }
        Object conf = props.get("confidence");
        if (conf != null && !(conf instanceof Number c && c.doubleValue() >= 0 && c.doubleValue() <= 1)) {
            throw ApiException.badRequest("confidence must be between 0 and 1");
        }
    }

    private Annotation load(UUID id) {
        return annotations.findById(id).orElseThrow(() -> ApiException.notFound("Annotation"));
    }

    private static View view(Annotation a) {
        return new View(a.getId(), a.getSurveyId(), a.getKind(), a.getGeometry(), a.getLabel(), a.getProperties(),
                a.getCreatedBy(), a.getCreatedAt(), a.getUpdatedAt());
    }
}
