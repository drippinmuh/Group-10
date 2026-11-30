package ca.sfu.cmpt276.marketplace.service;

import java.io.IOException;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import ca.sfu.cmpt276.marketplace.config.S3Properties;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Service 
public class ImageStorageService {
    private static final Logger log = LoggerFactory.getLogger(ImageStorageService.class);
    private final S3Client s3;
    private final S3Properties props;

    public ImageStorageService(S3Client s3, S3Properties props) {
        this.s3 = s3;
        this.props = props;
    }

    public String upload(MultipartFile file) {
        if (props.bucket() == null || props.bucket().isBlank()) {
            throw new ListingException("Image uploads are not configured.");
        }

        ImageType type = ImageType.from(file);

        String key = "listings/" + UUID.randomUUID() + "." + type.getExtension();

        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(props.bucket())
                    .key(key)
                    .contentType(type.getContentType())
                    .cacheControl("public, max-age=31536000, immutable")
                    .build();

            s3.putObject(request, RequestBody.fromBytes(file.getBytes()));
        } catch (SdkException | IOException e) {
            log.error("Failed to upload image to S3 with key {}", key, e);
            throw new ListingException("Image upload failed. Please try again later.");
        }

        return props.publicBaseUrl() + "/" + key;
    }

    public void delete(String url) {
        String prefix = props.publicBaseUrl() + "/";

        if (url == null || !url.startsWith(prefix)) {
            return;
        }

        String key = url.substring(prefix.length());

        try {
            s3.deleteObject(builder -> builder.bucket(props.bucket()).key(key));
        } catch (SdkException e) {
            log.warn("Failed to delete image from S3 with key {}", key, e);
        }
    }
}
