package com.agency.crm.system.service;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.system.entity.FileUpload;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * File upload gate (blueprint 7.5): extension whitelist, size cap and a
 * magic-byte check, so renaming {@code payload.exe} to {@code call.mp3} is
 * rejected instead of trusted.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FileValidator {

    /** Leading bytes we accept per extension, as hex prefixes. */
    private static final Map<String, List<String>> MAGIC_BYTES = Map.ofEntries(
            Map.entry("pdf", List.of("25504446")),                                   // %PDF
            Map.entry("jpg", List.of("ffd8ff")),
            Map.entry("jpeg", List.of("ffd8ff")),
            Map.entry("png", List.of("89504e470d0a1a0a")),
            Map.entry("webp", List.of("52494646")),                                  // RIFF....WEBP
            Map.entry("mp3", List.of("494433", "fffb", "fff3", "fff2", "fffa")),      // ID3 or MPEG frame
            Map.entry("wav", List.of("52494646")),                                    // RIFF....WAVE
            Map.entry("m4a", List.of("00000018667479", "00000020667479", "667479")),  // ftyp
            Map.entry("ogg", List.of("4f676753")),
            Map.entry("webm", List.of("1a45dfa3")),
            Map.entry("xlsx", List.of("504b0304")),                                   // zip container
            Map.entry("docx", List.of("504b0304")),
            Map.entry("xls", List.of("d0cf11e0a1b11ae1")));

    /** Text formats have no reliable signature; only extension and size apply. */
    private static final Set<String> SIGNATURE_EXEMPT = Set.of("csv", "txt");

    private static final Set<String> AUDIO_EXTENSIONS = Set.of("mp3", "wav", "m4a", "ogg", "webm");
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp");

    private final CrmProperties properties;

    public record ValidatedFile(String extension, String mimeType, long sizeBytes, String checksumSha256) {
    }

    public ValidatedFile validate(MultipartFile file, FileUpload.Category category) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("FILE_EMPTY", "No file was uploaded");
        }

        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String extension = extensionOf(originalName);
        if (extension.isEmpty()) {
            throw new BusinessRuleException("FILE_TYPE_UNKNOWN", "File must have an extension");
        }

        List<String> allowed = properties.getStorage().getAllowedExtensions();
        if (!allowed.isEmpty() && !allowed.contains(extension)) {
            throw new BusinessRuleException("FILE_TYPE_NOT_ALLOWED",
                    "." + extension + " files are not allowed. Allowed: " + String.join(", ", allowed));
        }

        long maxBytes = maxBytesFor(category, extension);
        if (file.getSize() > maxBytes) {
            throw new BusinessRuleException("FILE_TOO_LARGE",
                    "File is %.1f MB; the limit for this type is %d MB"
                            .formatted(file.getSize() / 1048576.0, maxBytes / 1048576));
        }

        byte[] head = readHead(file);
        if (!SIGNATURE_EXEMPT.contains(extension) && !signatureMatches(extension, head)) {
            throw new BusinessRuleException("FILE_CONTENT_MISMATCH",
                    "File contents do not match a ." + extension + " file");
        }

        if (category == FileUpload.Category.RECORDING && !AUDIO_EXTENSIONS.contains(extension)) {
            throw new BusinessRuleException("FILE_TYPE_NOT_ALLOWED",
                    "Call recordings must be an audio file (mp3, wav, m4a, ogg)");
        }
        if (category == FileUpload.Category.SELFIE && !IMAGE_EXTENSIONS.contains(extension)) {
            throw new BusinessRuleException("FILE_TYPE_NOT_ALLOWED", "Selfie must be an image file");
        }
        if (category == FileUpload.Category.PRESCRIPTION && !IMAGE_EXTENSIONS.contains(extension) && !extension.equals("pdf")) {
            throw new BusinessRuleException("FILE_TYPE_NOT_ALLOWED", "Prescriptions must be an image or PDF");
        }

        return new ValidatedFile(extension, resolveMimeType(file, extension), file.getSize(), checksum(file));
    }

    private long maxBytesFor(FileUpload.Category category, String extension) {
        CrmProperties.Storage.MaxSizeMb limits = properties.getStorage().getMaxSizeMb();
        int megabytes = switch (category) {
            case RECORDING -> limits.getRecording();
            case IMAGE, SELFIE, AVATAR, LOGO, PROOF -> limits.getImage();
            case PRESCRIPTION, DOCUMENT, POLICY -> limits.getDocument();
            default -> AUDIO_EXTENSIONS.contains(extension) ? limits.getRecording() : limits.getDefault();
        };
        return (long) megabytes * 1024 * 1024;
    }

    private boolean signatureMatches(String extension, byte[] head) {
        List<String> signatures = MAGIC_BYTES.get(extension);
        if (signatures == null || head.length == 0) {
            return true;
        }
        String hex = HexFormat.of().formatHex(head);
        // m4a/mov store 'ftyp' at offset 4, so also check a shifted window.
        String shifted = head.length > 4 ? HexFormat.of().formatHex(head).substring(8) : "";
        return signatures.stream().anyMatch(signature -> hex.startsWith(signature) || shifted.startsWith(signature));
    }

    private byte[] readHead(MultipartFile file) {
        try (var stream = file.getInputStream()) {
            byte[] buffer = new byte[16];
            int read = stream.read(buffer);
            if (read <= 0) {
                return new byte[0];
            }
            byte[] head = new byte[read];
            System.arraycopy(buffer, 0, head, 0, read);
            return head;
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_UNREADABLE", "Uploaded file could not be read");
        }
    }

    private String checksum(MultipartFile file) {
        try (var stream = file.getInputStream()) {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception ex) {
            log.warn("Checksum failed for upload: {}", ex.getMessage());
            return null;
        }
    }

    private String resolveMimeType(MultipartFile file, String extension) {
        if (file.getContentType() != null && !file.getContentType().isBlank()) {
            return file.getContentType();
        }
        return switch (extension) {
            case "pdf" -> "application/pdf";
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            case "m4a" -> "audio/mp4";
            case "ogg" -> "audio/ogg";
            case "webm" -> "audio/webm";
            case "csv" -> "text/csv";
            case "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            default -> "application/octet-stream";
        };
    }

    public String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
