package ca.sfu.cmpt276.marketplace;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.mock.web.MockMultipartFile;

import ca.sfu.cmpt276.marketplace.config.S3Properties;
import ca.sfu.cmpt276.marketplace.service.ImageStorageService;
import ca.sfu.cmpt276.marketplace.service.ListingException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

class ImageStorageServiceTests {

    private static final String BASE_URL = "https://test-bucket.s3.us-west-2.amazonaws.com";

    private static final byte[] PNG_BYTES = Arrays.copyOf(new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}, 16);

    private S3Client s3;
    private ImageStorageService service;

    @BeforeEach
    void setUp() {
        s3 = mock(S3Client.class);
        service = new ImageStorageService(s3, new S3Properties("test-bucket", "us-west-2"));
    }

    @Test
    void uploadPutsObjectUnderListingsPrefixWithDetectedType() {
        String url = service.upload(new MockMultipartFile("image", "photo.png", "image/png", PNG_BYTES));

        PutObjectRequest req = capturePut();
        assertEquals("test-bucket", req.bucket());
        assertTrue(req.key().matches("listings/[0-9a-f-]{36}\\.png"), req.key());
        assertEquals("image/png", req.contentType());
        assertEquals(BASE_URL + "/" + req.key(), url);
    }

    @Test
    void uploadIgnoresClientFilenameAndContentType() {
        service.upload(new MockMultipartFile("image", "../../evil.html", "text/html", PNG_BYTES));

        PutObjectRequest req = capturePut();
        assertTrue(req.key().endsWith(".png"), req.key());
        assertFalse(req.key().contains("evil"), req.key());
        assertEquals("image/png", req.contentType());
    }

    @Test
    void uploadRejectsInvalidImageWithoutCallingS3() {
        MockMultipartFile notImage = new MockMultipartFile(
                "image", "cat.png", "image/png", "hello".getBytes(StandardCharsets.UTF_8));

        ListingException e = assertThrows(ListingException.class, () -> service.upload(notImage));
        assertEquals("Image must be a JPEG, PNG, or WebP file.", e.getMessage());
        verifyNoInteractions(s3);
    }

    @Test
    void uploadWrapsS3Failure() {
        when(s3.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(SdkClientException.builder().message("no creds").build());

        ListingException e = assertThrows(ListingException.class,
                () -> service.upload(new MockMultipartFile("image", "photo.png", "image/png", PNG_BYTES)));
        assertEquals("Image upload failed. Please try again later.", e.getMessage());
    }

    @Test
    void uploadFailsClearlyWhenBucketNotConfigured() {
        ImageStorageService unconfigured = new ImageStorageService(s3, new S3Properties("", "us-west-2"));

        ListingException e = assertThrows(ListingException.class,
                () -> unconfigured.upload(new MockMultipartFile("image", "photo.png", "image/png", PNG_BYTES)));
        assertEquals("Image uploads are not configured.", e.getMessage());
        verifyNoInteractions(s3);
    }

    @Test
    void deleteRemovesOwnObject() {
        service.delete(BASE_URL + "/listings/abc.png");

        DeleteObjectRequest req = captureDelete();
        assertEquals("test-bucket", req.bucket());
        assertEquals("listings/abc.png", req.key());
    }

    @Test
    void deleteIgnoresForeignAndNullUrls() {
        service.delete("https://example.com/book.jpg");
        service.delete(null);

        verifyNoInteractions(s3);
    }

    @Test
    void deleteSwallowsS3Errors() {
        when(s3.deleteObject(ArgumentMatchers.<Consumer<DeleteObjectRequest.Builder>>any()))
                .thenThrow(SdkClientException.builder().message("network down").build());

        assertDoesNotThrow(() -> service.delete(BASE_URL + "/listings/abc.png"));
    }

    private PutObjectRequest capturePut() {
        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(captor.capture(), any(RequestBody.class));
        return captor.getValue();
    }

    // The service calls the deleteObject(Consumer<Builder>) overload, so capture the
    // lambda and run it against a fresh builder to see which bucket and key it set.
    @SuppressWarnings("unchecked")
    private DeleteObjectRequest captureDelete() {
        ArgumentCaptor<Consumer<DeleteObjectRequest.Builder>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(s3).deleteObject(captor.capture());
        DeleteObjectRequest.Builder builder = DeleteObjectRequest.builder();
        captor.getValue().accept(builder);
        return builder.build();
    }
}
