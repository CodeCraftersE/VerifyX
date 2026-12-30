package com.attendance.service;

import com.attendance.exception.ApiException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores biometric preview media encrypted at rest (AES-256-GCM) on local disk
 * and enforces an automatic retention policy for pending/orphaned request files.
 */
@Service
public class BiometricMediaStorage {

    private static final Logger log = LoggerFactory.getLogger(BiometricMediaStorage.class);
    private static final byte[] MAGIC = "ENC1".getBytes(StandardCharsets.US_ASCII);
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final Path rootDir;
    private final SecretKeySpec aesKey;
    private final int retentionDays;

    public BiometricMediaStorage(
            @Value("${app.media.upload-dir:uploads/biometrics}") String uploadDir,
            @Value("${app.media.encryption-key:${app.jwt.secret}}") String encryptionSecret,
            @Value("${app.media.retention-days:30}") int retentionDays
    ) {
        this.rootDir = Paths.get(uploadDir).toAbsolutePath().normalize();
        this.aesKey = deriveAes256Key(encryptionSecret);
        this.retentionDays = Math.max(1, retentionDays);
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not initialize biometric media directory: " + this.rootDir, ex);
        }
    }

    public String saveCurrent(Long userId, String modality, MultipartFile file) {
        String ext = extractExtension(file.getOriginalFilename(), modality);
        String filename = String.format("user_%d_%s_current%s", userId, modality.toLowerCase(), ext);
        return writeEncryptedFile(filename, file);
    }

    public String saveRequest(Long requestId, String modality, MultipartFile file) {
        String ext = extractExtension(file.getOriginalFilename(), modality);
        String filename = String.format("req_%d_%s%s", requestId, modality.toLowerCase(), ext);
        return writeEncryptedFile(filename, file);
    }

    public String promoteRequestToCurrent(Long userId, String modality, String requestFilename) {
        if (requestFilename == null || requestFilename.isBlank()) {
            return null;
        }
        Path src = resolveSafe(requestFilename);
        if (!Files.exists(src)) {
            return null;
        }
        String ext = extractExtension(requestFilename, modality);
        String targetName = String.format("user_%d_%s_current%s", userId, modality.toLowerCase(), ext);
        Path target = resolveSafe(targetName);
        try {
            Files.move(src, target, StandardCopyOption.REPLACE_EXISTING);
            return targetName;
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to promote approved media file");
        }
    }

    public void deleteQuietly(String filename) {
        if (filename == null || filename.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(resolveSafe(filename));
        } catch (IOException ignored) {
            // Best-effort cleanup
        }
    }

    public Path loadPath(String filename) {
        if (filename == null || filename.isBlank()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Media file not available");
        }
        Path path = resolveSafe(filename);
        if (!Files.exists(path)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Media file not found on disk");
        }
        return path;
    }

    public byte[] loadDecryptedBytes(String filename) {
        Path path = loadPath(filename);
        try {
            byte[] raw = Files.readAllBytes(path);
            if (isEncrypted(raw)) {
                return decrypt(raw);
            }
            // Backward compatibility for any pre-encryption preview file
            return raw;
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to read biometric media file");
        }
    }

    /**
     * Automatically deletes pending/orphaned request preview files older than retentionDays
     * so stale biometric media does not persist indefinitely on disk.
     */
    @Scheduled(cron = "0 0 3 * * *")
    public int cleanupExpiredRequestFiles() {
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        int deleted = 0;
        try (Stream<Path> stream = Files.list(rootDir)) {
            for (Path file : stream.toList()) {
                String name = file.getFileName().toString();
                if (!name.startsWith("req_")) {
                    continue;
                }
                FileTime modified = Files.getLastModifiedTime(file);
                if (modified.toInstant().isBefore(cutoff)) {
                    Files.deleteIfExists(file);
                    deleted++;
                }
            }
        } catch (IOException ex) {
            log.warn("Biometric media retention cleanup failed: {}", ex.getMessage());
        }
        if (deleted > 0) {
            log.info("Retention cleanup removed {} expired pending biometric preview file(s)", deleted);
        }
        return deleted;
    }

    public String guessContentType(String filename, String modality) {
        String lower = filename == null ? "" : filename.toLowerCase();
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".webm")) return "audio/webm";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".m4a")) return "audio/mp4";
        return "VOICE".equalsIgnoreCase(modality) ? "audio/webm" : "image/jpeg";
    }

    private String writeEncryptedFile(String filename, MultipartFile file) {
        Path target = resolveSafe(filename);
        try {
            byte[] encrypted = encrypt(file.getBytes());
            Files.write(target, encrypted);
            return filename;
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to save biometric media file");
        }
    }

    private byte[] encrypt(byte[] plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(MAGIC.length + iv.length + ciphertext.length)
                    .put(MAGIC)
                    .put(iv)
                    .put(ciphertext)
                    .array();
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to encrypt biometric media");
        }
    }

    private byte[] decrypt(byte[] data) {
        try {
            int offset = MAGIC.length;
            byte[] iv = Arrays.copyOfRange(data, offset, offset + IV_LENGTH);
            byte[] ciphertext = Arrays.copyOfRange(data, offset + IV_LENGTH, data.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to decrypt biometric media");
        }
    }

    private boolean isEncrypted(byte[] data) {
        if (data.length <= MAGIC.length + IV_LENGTH) {
            return false;
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private SecretKeySpec deriveAes256Key(String secret) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha.digest((secret == null ? "default-secret" : secret).getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Could not derive AES-256 key", ex);
        }
    }

    private Path resolveSafe(String filename) {
        Path resolved = rootDir.resolve(filename).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid media file path");
        }
        return resolved;
    }

    private String extractExtension(String originalName, String modality) {
        if (originalName != null && originalName.contains(".")) {
            String ext = originalName.substring(originalName.lastIndexOf('.')).toLowerCase();
            if (ext.matches("\\.[a-z0-9]{2,5}")) {
                return ext;
            }
        }
        return "VOICE".equalsIgnoreCase(modality) ? ".webm" : ".jpg";
    }
}
