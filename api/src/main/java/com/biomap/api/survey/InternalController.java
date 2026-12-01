package com.biomap.api.survey;

import com.biomap.api.common.ApiException;
import com.biomap.api.config.AppProperties;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/**
 * Called only by the photogrammetry worker over the VPC. Authenticated with a shared token
 * (constant-time compared). In AWS the security group also blocks this from the internet:
 * CloudFront only forwards /api/* paths that are not /api/internal/*.
 */
@RestController
public class InternalController {
    private final SurveyService service;
    private final byte[] token;

    public InternalController(SurveyService service, AppProperties props) {
        this.service = service;
        this.token = props.worker().internalToken().getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/api/internal/surveys/{surveyId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void status(@PathVariable UUID surveyId,
                       @RequestHeader(value = "X-Internal-Token", required = false) String provided,
                       @RequestBody SurveyService.WorkerUpdate update) {
        if (provided == null || !MessageDigest.isEqual(token, provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", "Bad internal token");
        }
        if (update.status() == null) throw ApiException.badRequest("status is required");
        service.applyWorkerUpdate(surveyId, update);
    }
}
