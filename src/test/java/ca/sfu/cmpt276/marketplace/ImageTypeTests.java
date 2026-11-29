package ca.sfu.cmpt276.marketplace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import ca.sfu.cmpt276.marketplace.service.ImageType;
import ca.sfu.cmpt276.marketplace.service.ListingException;

class ImageTypeTests {

    private static final byte[] JPEG_BYTES = pad(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

    private static final byte[] PNG_BYTES = pad(new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});

    private static final byte[] WEBP_BYTES = pad(new byte[] {
            'R', 'I', 'F', 'F', 0x10, 0x00, 0x00, 0x00, 'W', 'E', 'B', 'P'});

    private static final byte[] WAV_BYTES = pad(new byte[] {
            'R', 'I', 'F', 'F', 0x10, 0x00, 0x00, 0x00, 'W', 'A', 'V', 'E'});

    @Test
    void detectsJpeg() {
        assertEquals(ImageType.JPEG, ImageType.from(file(JPEG_BYTES)));
    }

    @Test
    void detectsPng() {
        assertEquals(ImageType.PNG, ImageType.from(file(PNG_BYTES)));
    }

    @Test
    void detectsWebp() {
        assertEquals(ImageType.WEBP, ImageType.from(file(WEBP_BYTES)));
    }

    @Test
    void rejectsNonImageBytesEvenWithImageContentType() {
        MockMultipartFile f = new MockMultipartFile(
                "image", "cat.png", "image/png", "<html>hi</html>".getBytes(StandardCharsets.UTF_8));
        assertRejected(f, "Image must be a JPEG, PNG, or WebP file.");
    }

    @Test
    void rejectsRiffFileThatIsNotWebp() {
        assertRejected(file(WAV_BYTES), "Image must be a JPEG, PNG, or WebP file.");
    }

    @Test
    void rejectsFileShorterThanAnySignature() {
        assertRejected(file(new byte[] {(byte) 0xFF, (byte) 0xD8}), "Image must be a JPEG, PNG, or WebP file.");
    }

    @Test
    void rejectsEmptyFile() {
        assertRejected(file(new byte[0]), "Image file is empty.");
    }

    @Test
    void rejectsFileOverFiveMegabytes() {
        byte[] big = Arrays.copyOf(PNG_BYTES, (int) ImageType.MAX_BYTES + 1);
        assertRejected(file(big), "Image must be 5 MB or smaller.");
    }

    @Test
    void acceptsFileOfExactlyFiveMegabytes() {
        byte[] max = Arrays.copyOf(PNG_BYTES, (int) ImageType.MAX_BYTES);
        assertEquals(ImageType.PNG, ImageType.from(file(max)));
    }

    private static void assertRejected(MockMultipartFile f, String expectedMessage) {
        ListingException e = assertThrows(ListingException.class, () -> ImageType.from(f));
        assertEquals(expectedMessage, e.getMessage());
    }

    private static MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("image", "photo", "image/png", bytes);
    }

    private static byte[] pad(byte[] header) {
        return Arrays.copyOf(header, header.length + 8);
    }
}
