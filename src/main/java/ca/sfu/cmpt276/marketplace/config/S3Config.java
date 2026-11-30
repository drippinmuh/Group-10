package ca.sfu.cmpt276.marketplace.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.regions.Region;

@Configuration
@EnableConfigurationProperties(S3Properties.class)
public class S3Config {
    @Bean 
    public S3Client s3Client(S3Properties s3Properties) {

        Region region = Region.of(s3Properties.region());
        return S3Client.builder()
                .region(region)
                .build();
    }
}
