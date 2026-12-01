package com.biomap.api.annotation;

import com.biomap.api.common.ApiException;
import com.biomap.api.user.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class AnnotationController {
    private final AnnotationService service;
    private final CurrentUserService currentUser;

    public AnnotationController(AnnotationService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    public record CreateRequest(@NotNull Annotation.Kind kind, @NotNull Map<String, Object> geometry,
                                @NotBlank @Size(max = 200) String label, Map<String, Object> properties) {}

    public record UpdateRequest(Map<String, Object> geometry, @Size(max = 200) String label,
                                Map<String, Object> properties) {}

    @GetMapping("/api/surveys/{surveyId}/annotations")
    public List<AnnotationService.View> list(@PathVariable UUID surveyId,
                                             @RequestParam(required = false) Annotation.Kind kind,
                                             @RequestParam(required = false) String bbox) {
        return service.list(surveyId, currentUser.require().getId(), kind, parseBbox(bbox));
    }

    @PostMapping("/api/surveys/{surveyId}/annotations")
    @ResponseStatus(HttpStatus.CREATED)
    public AnnotationService.View create(@PathVariable UUID surveyId, @Valid @RequestBody CreateRequest req) {
        return service.create(surveyId, currentUser.require().getId(),
                new AnnotationService.Input(req.kind(), req.geometry(), req.label(), req.properties()));
    }

    @PutMapping("/api/annotations/{id}")
    public AnnotationService.View update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        return service.update(id, currentUser.require().getId(),
                new AnnotationService.Input(null, req.geometry(), req.label(), req.properties()));
    }

    @DeleteMapping("/api/annotations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id, currentUser.require().getId());
    }

    @GetMapping("/api/surveys/{surveyId}/annotations/export.geojson")
    public ResponseEntity<Map<String, Object>> export(@PathVariable UUID surveyId) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/geo+json"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"annotations-" + surveyId + ".geojson\"")
                .body(service.exportGeoJson(surveyId, currentUser.require().getId()));
    }

    @GetMapping("/api/projects/{projectId}/species-summary")
    public List<AnnotationRepository.SpeciesTally> summary(@PathVariable UUID projectId) {
        return service.speciesSummary(projectId, currentUser.require().getId());
    }

    private static double[] parseBbox(String bbox) {
        if (bbox == null || bbox.isBlank()) return null;
        try {
            double[] b = Arrays.stream(bbox.split(",")).mapToDouble(Double::parseDouble).toArray();
            if (b.length != 4) throw new NumberFormatException();
            return b;
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("bbox must be minLon,minLat,maxLon,maxLat");
        }
    }
}
