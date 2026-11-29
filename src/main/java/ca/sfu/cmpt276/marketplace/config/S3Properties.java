package ca.sfu.cmpt276.marketplace.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.s3")
public record S3Properties(String bucketName, String region) {

    public S3Properties(String bucketName, String region) {
        this.bucketName = bucketName;
        this.region = region;
    }

    public String publicBaseUrl() {
        return String.format("https://%s.s3.%s.amazonaws.com", bucketName, region);
    }
}
