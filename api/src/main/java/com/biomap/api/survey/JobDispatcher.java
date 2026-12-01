package com.biomap.api.survey;

import com.biomap.api.config.AppProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Hands a survey to the photogrammetry worker: one SQS message per job.
 * If WORKER_INSTANCE_ID is set, also starts the worker EC2 instance, which stops itself when idle.
 * That keeps the 8 GB processing box off (and off your credits) except while jobs run.
 */
@Component
public class JobDispatcher {
    private static final Logger log = LoggerFactory.getLogger(JobDispatcher.class);

    private final SqsClient sqs;
    private final Ec2Client ec2;
    private final ObjectMapper json;
    private final AppProperties props;

    public JobDispatcher(SqsClient sqs, Ec2Client ec2, ObjectMapper json, AppProperties props) {
        this.sqs = sqs;
        this.ec2 = ec2;
        this.json = json;
        this.props = props;
    }

    public void dispatch(Survey survey, String bucket) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("surveyId", survey.getId().toString());
        msg.put("projectId", survey.getProjectId().toString());
        msg.put("bucket", bucket);
        msg.put("imagesPrefix", StorageService.rawImagesPrefix(survey.getProjectId(), survey.getId()));
        msg.put("outputPrefix", StorageService.processedPrefix(survey.getProjectId(), survey.getId()));
        msg.put("options", survey.getOptions());
        try {
            sqs.sendMessage(r -> r.queueUrl(props.queue().url()).messageBody(toJson(msg)));
        } catch (RuntimeException e) {
            throw new IllegalStateException("Could not queue the processing job", e);
        }
        wakeWorker();
    }

    private void wakeWorker() {
        String id = props.worker().instanceId();
        if (id == null || id.isBlank()) return;
        try {
            ec2.startInstances(r -> r.instanceIds(id)); // no-op if already running
        } catch (RuntimeException e) {
            // The job is safely queued; it will run when the worker next starts.
            log.warn("Could not start worker instance {}: {}", id, e.getMessage());
        }
    }

    private String toJson(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
