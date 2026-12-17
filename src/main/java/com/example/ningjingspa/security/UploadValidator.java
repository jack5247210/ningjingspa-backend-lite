package com.example.ningjingspa.security;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Safe image upload validator: enforces size limit, extension whitelist, magic bytes,
 * UUID filename generation, and path traversal checks.
 */
public final class UploadValidator {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5 MB
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");

    private UploadValidator() {}

    public static String saveValidatedImage(MultipartFile file, String localUploadDir) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("請選擇要上傳的圖片檔案");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("圖片大小不可超過 5MB");
        }

        String originalFilename = file.getOriginalFilename();
        String extension = extractExtension(originalFilename);
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException("僅允許上傳 JPG、PNG 或 WebP 格式的圖片");
        }

        if (!hasValidImageMagicBytes(file)) {
            throw new IllegalArgumentException("檔案內容與圖片格式不符");
        }

        String safeFileName = UUID.randomUUID() + extension;
        Path uploadRoot = Paths.get(localUploadDir).toAbsolutePath().normalize();
        if (!Files.exists(uploadRoot)) {
            Files.createDirectories(uploadRoot);
        }

        Path targetPath = uploadRoot.resolve(safeFileName).normalize();
        if (!targetPath.startsWith(uploadRoot)) {
            throw new IllegalArgumentException("無效的檔案路徑");
        }

        try (InputStream in = file.getInputStream()) {
            Files.copy(in, targetPath, StandardCopyOption.REPLACE_EXISTING);
        }

        return safeFileName;
    }

    private static String extractExtension(String filename) {
        if (filename == null) {
            return "";
        }
        String baseName = Paths.get(filename).getFileName().toString();
        int dotIdx = baseName.lastIndexOf('.');
        if (dotIdx < 0) {
            return "";
        }
        return baseName.substring(dotIdx).toLowerCase(Locale.ROOT);
    }

    private static boolean hasValidImageMagicBytes(MultipartFile file) throws IOException {
        byte[] header = new byte[12];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.read(header);
        }
        if (read < 4) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (read >= 8
                && (header[0] & 0xFF) == 0x89 && header[1] == 0x50
                && header[2] == 0x4E && header[3] == 0x47
                && header[4] == 0x0D && header[5] == 0x0A
                && header[6] == 0x1A && header[7] == 0x0A) {
            return true;
        }
        // WebP: RIFF....WEBP
        return read >= 12
                && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
    }
}
