package com.biomap.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        List<String> corsOrigins,
        Auth auth,
        Aws aws,
        Storage storage,
        Queue queue,
        Worker worker,
        Billing billing
) {
    public record Auth(String mode, String issuerUri, String clientId, String userinfoUri, String devSecret) {
        public boolean isDev() { return "dev".equalsIgnoreCase(mode); }
    }

    public record Aws(String region, String s3Endpoint, String sqsEndpoint, String publicS3Endpoint, boolean pathStyle) {}

    public record Storage(String bucket, int presignMinutes) {}

    public record Queue(String url) {}

    public record Worker(String instanceId, String internalToken) {}

    public record Billing(String provider, Razorpay razorpay) {
        public record Razorpay(String keyId, String keySecret, String webhookSecret, String planIdPro) {}
    }
}
