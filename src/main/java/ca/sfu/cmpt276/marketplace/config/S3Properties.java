package ca.sfu.cmpt276.marketplace.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.s3")
public record S3Properties(String bucket, String region) {

    public String publicBaseUrl() {
        return String.format("https://%s.s3.%s.amazonaws.com", bucket, region);
    }
}
