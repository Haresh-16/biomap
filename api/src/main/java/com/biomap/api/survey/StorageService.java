package com.biomap.api.survey;

import com.biomap.api.config.AppProperties;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.S3Object;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Key layout in the single data bucket:
 *   raw/{projectId}/{surveyId}/images/{file}        source drone images (lifecycle-expired after processing)
 *   processed/{projectId}/{surveyId}/...             orthophoto COG, GLB model, thumbnails
 * The bucket is private; browsers only ever get short-lived presigned URLs.
 */
@Service
public class StorageService {
    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;
    private final Duration ttl;

    public StorageService(S3Client s3, S3Presigner presigner, AppProperties props) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = props.storage().bucket();
        this.ttl = Duration.ofMinutes(props.storage().presignMinutes());
    }

    public static String rawImagesPrefix(UUID projectId, UUID surveyId) {
        return "raw/" + projectId + "/" + surveyId + "/images/";
    }

    public static String processedPrefix(UUID projectId, UUID surveyId) {
        return "processed/" + projectId + "/" + surveyId + "/";
    }

    public String bucket() { return bucket; }

    public String presignPut(String key, String contentType) {
        return presigner.presignPutObject(r -> r
                .signatureDuration(ttl)
                .putObjectRequest(p -> p.bucket(bucket).key(key).contentType(contentType)))
                .url().toString();
    }

    public String presignGet(String key) {
        return presigner.presignGetObject(r -> r
                .signatureDuration(ttl)
                .getObjectRequest(g -> g.bucket(bucket).key(key)))
                .url().toString();
    }

    public List<S3Object> list(String prefix) {
        List<S3Object> out = new ArrayList<>();
        s3.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(prefix).build())
                .contents().forEach(out::add);
        return out;
    }

    /** Best-effort cleanup when a project or survey is deleted. */
    public void deletePrefix(String prefix) {
        List<ObjectIdentifier> batch = new ArrayList<>();
        for (S3Object o : list(prefix)) {
            batch.add(ObjectIdentifier.builder().key(o.key()).build());
            if (batch.size() == 1000) { flush(batch); batch.clear(); }
        }
        if (!batch.isEmpty()) flush(batch);
    }

    private void flush(List<ObjectIdentifier> keys) {
        s3.deleteObjects(DeleteObjectsRequest.builder().bucket(bucket)
                .delete(Delete.builder().objects(keys).quiet(true).build()).build());
    }
}
