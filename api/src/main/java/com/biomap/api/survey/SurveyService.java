package com.biomap.api.survey;

import com.biomap.api.billing.EntitlementService;
import com.biomap.api.common.ApiException;
import com.biomap.api.project.Project;
import com.biomap.api.project.ProjectAccessService;
import com.biomap.api.project.ProjectRepository;
import com.biomap.api.project.ProjectRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class SurveyService {
    /** ODM can't reconstruct from fewer views than this; real surveys use 30+. */
    static final int MIN_IMAGES = 5;
    private static final Set<String> IMAGE_EXT = Set.of("jpg", "jpeg", "tif", "tiff", "png", "dng");
    /** Ground control / geolocation sidecar files ODM understands. */
    private static final Set<String> SIDECARS = Set.of("gcp_list.txt", "geo.txt", "image_groups.txt");
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9._-]{1,180}");

    private final SurveyRepository surveys;
    private final ProjectRepository projects;
    private final ProjectAccessService access;
    private final EntitlementService entitlements;
    private final StorageService storage;
    private final JobDispatcher dispatcher;

    public SurveyService(SurveyRepository surveys, ProjectRepository projects, ProjectAccessService access,
                         EntitlementService entitlements, StorageService storage, JobDispatcher dispatcher) {
        this.surveys = surveys;
        this.projects = projects;
        this.access = access;
        this.entitlements = entitlements;
        this.storage = storage;
        this.dispatcher = dispatcher;
    }

    public record CreateSurvey(String name, LocalDate capturedOn, String quality, boolean model3d) {}

    public record FileSpec(String name, String contentType) {}

    public record UploadUrl(String name, String key, String url) {}

    public record SurveyView(UUID id, UUID projectId, String name, LocalDate capturedOn, Survey.Status status,
                             int progress, int imageCount, Map<String, Object> options, String error,
                             List<Double> bounds, Instant createdAt, Instant queuedAt, Instant completedAt,
                             String orthophotoUrl, String modelUrl) {}

    @Transactional(readOnly = true)
    public List<SurveyView> list(UUID projectId, UUID userId) {
        access.require(projectId, userId, ProjectRole.VIEWER);
        return surveys.findByProjectIdOrderByCapturedOnDescCreatedAtDesc(projectId).stream()
                .map(s -> view(s, false)).toList();
    }

    @Transactional
    public SurveyView create(UUID projectId, UUID userId, CreateSurvey req) {
        access.require(projectId, userId, ProjectRole.EDITOR);
        Project project = projects.findById(projectId).orElseThrow(() -> ApiException.notFound("Project"));
        if (req.model3d()) entitlements.checkModel3d(project.getOwnerId());
        String quality = req.quality() == null ? "standard" : req.quality().toLowerCase(Locale.ROOT);
        if (!Set.of("fast", "standard", "high").contains(quality)) {
            throw ApiException.badRequest("quality must be fast, standard or high");
        }
        var survey = new Survey(projectId, req.name().trim(), req.capturedOn(),
                Map.of("quality", quality, "model3d", req.model3d()), userId);
        return view(surveys.save(survey), false);
    }

    @Transactional(readOnly = true)
    public SurveyView get(UUID surveyId, UUID userId) {
        Survey s = load(surveyId);
        access.require(s.getProjectId(), userId, ProjectRole.VIEWER);
        return view(s, true);
    }

    @Transactional(readOnly = true)
    public List<UploadUrl> uploadUrls(UUID surveyId, UUID userId, List<FileSpec> files) {
        Survey s = load(surveyId);
        access.require(s.getProjectId(), userId, ProjectRole.EDITOR);
        if (s.getStatus() == Survey.Status.QUEUED || s.getStatus() == Survey.Status.PROCESSING) {
            throw ApiException.conflict("Survey is being processed; wait for it to finish before adding images");
        }
        String prefix = StorageService.rawImagesPrefix(s.getProjectId(), s.getId());
        Set<String> names = new HashSet<>();
        for (S3Object o : storage.list(prefix)) names.add(o.key().substring(prefix.length()));
        int newImages = 0;
        for (FileSpec f : files) {
            validateName(f.name());
            if (isImage(f.name()) && names.add(f.name())) newImages++;
        }
        long existingImages = names.stream().filter(SurveyService::isImage).count() - newImages;
        Project project = projects.findById(s.getProjectId()).orElseThrow();
        entitlements.checkImageCount(project.getOwnerId(), (int) (existingImages + newImages));

        return files.stream().map(f -> {
            String key = prefix + f.name();
            String type = f.contentType() == null || f.contentType().isBlank() ? "application/octet-stream" : f.contentType();
            return new UploadUrl(f.name(), key, storage.presignPut(key, type));
        }).toList();
    }

    @Transactional
    public SurveyView process(UUID surveyId, UUID userId) {
        Survey s = load(surveyId);
        access.require(s.getProjectId(), userId, ProjectRole.EDITOR);
        if (!s.canQueue()) throw ApiException.conflict("Survey is already " + s.getStatus());
        Project project = projects.findById(s.getProjectId()).orElseThrow();
        UUID owner = project.getOwnerId();

        int images = (int) storage.list(StorageService.rawImagesPrefix(s.getProjectId(), s.getId())).stream()
                .filter(o -> isImage(o.key())).count();
        if (images < MIN_IMAGES) {
            throw ApiException.badRequest("Upload at least " + MIN_IMAGES + " overlapping images (found " + images + ")");
        }
        entitlements.checkImageCount(owner, images);
        if (s.wants3d()) entitlements.checkModel3d(owner);
        entitlements.checkCanQueueJob(owner);

        s.setImageCount(images);
        s.setStatus(Survey.Status.QUEUED);
        s.setProgress(0);
        s.setError(null);
        s.setQueuedAt(Instant.now());
        s.setCompletedAt(null);
        surveys.saveAndFlush(s);
        dispatcher.dispatch(s, storage.bucket()); // throws -> transaction rolls back, survey stays re-queueable
        return view(s, false);
    }

    @Transactional
    public void delete(UUID surveyId, UUID userId) {
        Survey s = load(surveyId);
        access.require(s.getProjectId(), userId, ProjectRole.EDITOR);
        surveys.delete(s);
        storage.deletePrefix(StorageService.rawImagesPrefix(s.getProjectId(), s.getId()));
        storage.deletePrefix(StorageService.processedPrefix(s.getProjectId(), s.getId()));
    }

    /** Status reports from the worker. Ignores stale or out-of-order updates. */
    @Transactional
    public void applyWorkerUpdate(UUID surveyId, WorkerUpdate u) {
        Survey s = load(surveyId);
        Survey.Status next = u.status();
        boolean allowed = switch (s.getStatus()) {
            case QUEUED -> next == Survey.Status.PROCESSING || next == Survey.Status.COMPLETED || next == Survey.Status.FAILED;
            case PROCESSING -> next == Survey.Status.PROCESSING || next == Survey.Status.COMPLETED || next == Survey.Status.FAILED;
            default -> false;
        };
        if (!allowed) return;
        s.setStatus(next);
        if (u.progress() != null) s.setProgress(u.progress());
        if (u.odmTaskId() != null) s.setOdmTaskId(u.odmTaskId());
        if (next == Survey.Status.FAILED) {
            s.setError(u.error() == null ? "Processing failed" : truncate(u.error(), 4000));
        }
        if (next == Survey.Status.COMPLETED) {
            String expected = StorageService.processedPrefix(s.getProjectId(), s.getId());
            if (u.orthophotoKey() != null && u.orthophotoKey().startsWith(expected)) s.setOrthophotoKey(u.orthophotoKey());
            if (u.modelKey() != null && u.modelKey().startsWith(expected)) s.setModelKey(u.modelKey());
            if (u.bounds() != null && u.bounds().size() == 4) s.setBounds(u.bounds());
            s.setProgress(100);
            s.setCompletedAt(Instant.now());
        }
    }

    public record WorkerUpdate(Survey.Status status, Integer progress, String error, String orthophotoKey,
                               String modelKey, List<Double> bounds, String odmTaskId) {}

    Survey load(UUID id) {
        return surveys.findById(id).orElseThrow(() -> ApiException.notFound("Survey"));
    }

    private SurveyView view(Survey s, boolean withAssets) {
        String ortho = withAssets && s.getOrthophotoKey() != null ? storage.presignGet(s.getOrthophotoKey()) : null;
        String model = withAssets && s.getModelKey() != null ? storage.presignGet(s.getModelKey()) : null;
        return new SurveyView(s.getId(), s.getProjectId(), s.getName(), s.getCapturedOn(), s.getStatus(),
                s.getProgress(), s.getImageCount(), s.getOptions(), s.getError(), s.getBounds(),
                s.getCreatedAt(), s.getQueuedAt(), s.getCompletedAt(), ortho, model);
    }

    static boolean isImage(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && IMAGE_EXT.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    static void validateName(String name) {
        if (name == null || !SAFE_NAME.matcher(name).matches() || name.startsWith(".")) {
            throw ApiException.badRequest("Invalid file name: " + name + " (letters, digits, . _ - only)");
        }
        if (!isImage(name) && !SIDECARS.contains(name.toLowerCase(Locale.ROOT))) {
            throw ApiException.badRequest("Unsupported file: " + name + " (images, gcp_list.txt or geo.txt)");
        }
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
