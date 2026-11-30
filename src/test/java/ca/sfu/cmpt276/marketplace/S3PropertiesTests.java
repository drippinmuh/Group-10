package ca.sfu.cmpt276.marketplace;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import ca.sfu.cmpt276.marketplace.config.S3Properties;

class S3PropertiesTests {
    @Test
    void publicBaseUrlUsesVirtualHostedStyle() {
        S3Properties props = new S3Properties("test-bucket", "us-west-2");
        assertEquals("https://test-bucket.s3.us-west-2.amazonaws.com", props.publicBaseUrl());
    }
}