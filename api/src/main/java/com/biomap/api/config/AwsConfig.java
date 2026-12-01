package com.biomap.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.sqs.SqsClient;

import java.net.URI;

/**
 * AWS clients. Credentials come from the default provider chain:
 * the EC2 instance role in AWS, env vars / ~/.aws locally (MinIO and ElasticMQ accept any key).
 */
@Configuration
public class AwsConfig {

    @Bean
    S3Client s3Client(AppProperties props) {
        var aws = props.aws();
        var b = S3Client.builder()
                .region(Region.of(aws.region()))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(aws.pathStyle()).build());
        if (notBlank(aws.s3Endpoint())) b.endpointOverride(URI.create(aws.s3Endpoint()));
        return b.build();
    }

    /** Presigned URLs are opened by the browser, so locally they must point at the host-visible MinIO address. */
    @Bean
    S3Presigner s3Presigner(AppProperties props) {
        var aws = props.aws();
        var b = S3Presigner.builder()
                .region(Region.of(aws.region()))
                .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(aws.pathStyle()).build());
        String endpoint = notBlank(aws.publicS3Endpoint()) ? aws.publicS3Endpoint() : aws.s3Endpoint();
        if (notBlank(endpoint)) b.endpointOverride(URI.create(endpoint));
        return b.build();
    }

    @Bean
    SqsClient sqsClient(AppProperties props) {
        var aws = props.aws();
        var b = SqsClient.builder().region(Region.of(aws.region()));
        if (notBlank(aws.sqsEndpoint())) b.endpointOverride(URI.create(aws.sqsEndpoint()));
        return b.build();
    }

    @Bean
    Ec2Client ec2Client(AppProperties props) {
        return Ec2Client.builder().region(Region.of(props.aws().region())).build();
    }

    static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
