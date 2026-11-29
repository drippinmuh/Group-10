package ca.sfu.cmpt276.marketplace.service;

import java.io.IOException;

import org.springframework.web.multipart.MultipartFile;

public enum ImageType {

    JPEG("jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("png", "image/png", new byte[] {(byte) 0x89, (byte) 0x50, (byte) 0x4E, (byte) 0x47, (byte) 0x0D, (byte) 0x0A, (byte) 0x1A, (byte) 0x0A}),
    WEBP("webp", "image/webp", new byte[] {(byte) 0x52, (byte) 0x49, (byte) 0x46, (byte) 0x46});

    private final String extension;
    private final String contentType;
    private final byte[] signature;
    public static final long MAX_BYTES = 5 * 1024 * 1024; // 5 MB

    public static ImageType from(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ListingException("Image file is empty.");
        }

        if (file.getSize() > MAX_BYTES) {
            throw new ListingException("Image must be 5 MB or smaller.");
        }

        try {
            byte[] header = file.getInputStream().readNBytes(12);

            for (ImageType type : ImageType.values()) {
                if (type.matches(header)) {
                    return type;
                }
            }
        } catch (IOException e) {
            throw new ListingException("Image upload failed. Please try again later.");
        }

        throw new ListingException("Image must be a JPEG, PNG, or WebP file.");
    }

    ImageType(String extension, String contentType, byte[] signature) {
        this.extension = extension;
        this.contentType = contentType;
        this.signature = signature;
    }

    public String getExtension() {
        return extension;
    }

    public String getContentType() {
        return contentType;
    }

    private boolean matches(byte[] header) {
        if (header.length < signature.length) {
            return false;
        }

        for (int i = 0; i < signature.length; i++) {
            if (header[i] != signature[i]) {
                return false;
            }
        }

        // special case when WAV is identified as WEBP; check for "WEBP" in the header
        if (this == WEBP) {
            return header.length >= 12
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
        }
        return true;
    }
}
