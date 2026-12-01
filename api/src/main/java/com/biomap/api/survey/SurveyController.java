package com.biomap.api.survey;

import com.biomap.api.user.CurrentUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
public class SurveyController {
    private final SurveyService service;
    private final CurrentUserService currentUser;

    public SurveyController(SurveyService service, CurrentUserService currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    public record CreateRequest(@NotBlank @Size(max = 200) String name, LocalDate capturedOn,
                                String quality, boolean model3d) {}

    public record UploadRequest(@NotEmpty @Size(max = 500) List<SurveyService.FileSpec> files) {}

    @GetMapping("/api/projects/{projectId}/surveys")
    public List<SurveyService.SurveyView> list(@PathVariable UUID projectId) {
        return service.list(projectId, currentUser.require().getId());
    }

    @PostMapping("/api/projects/{projectId}/surveys")
    @ResponseStatus(HttpStatus.CREATED)
    public SurveyService.SurveyView create(@PathVariable UUID projectId, @Valid @RequestBody CreateRequest req) {
        return service.create(projectId, currentUser.require().getId(),
                new SurveyService.CreateSurvey(req.name(), req.capturedOn(), req.quality(), req.model3d()));
    }

    @GetMapping("/api/surveys/{surveyId}")
    public SurveyService.SurveyView get(@PathVariable UUID surveyId) {
        return service.get(surveyId, currentUser.require().getId());
    }

    /** Step 1 of upload: get presigned PUT URLs; the browser then uploads straight to S3. */
    @PostMapping("/api/surveys/{surveyId}/upload-urls")
    public List<SurveyService.UploadUrl> uploadUrls(@PathVariable UUID surveyId, @Valid @RequestBody UploadRequest req) {
        return service.uploadUrls(surveyId, currentUser.require().getId(), req.files());
    }

    /** Step 2: queue photogrammetry over whatever is uploaded. */
    @PostMapping("/api/surveys/{surveyId}/process")
    public SurveyService.SurveyView process(@PathVariable UUID surveyId) {
        return service.process(surveyId, currentUser.require().getId());
    }

    @DeleteMapping("/api/surveys/{surveyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID surveyId) {
        service.delete(surveyId, currentUser.require().getId());
    }
}
