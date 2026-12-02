package com.agency.crm.system.service;

import com.agency.crm.common.config.CrmProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Files on the server's private disk (blueprint: no S3 in V1).
 *
 * <p>Keys are random, so a filename can never be guessed, and every key is
 * resolved back inside the configured root before use — a key containing
 * {@code ../} is rejected rather than escaping the root.
 */
@Service
@ConditionalOnProperty(name = "crm.storage.provider", havingValue = "local", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class LocalDiskStorageService implements StorageService {

    private static final DateTimeFormatter YEAR = DateTimeFormatter.ofPattern("yyyy");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM");

    private final CrmProperties properties;
    private Path root;

    @PostConstruct
    void init() {
        this.root = Paths.get(properties.getStorage().getLocal().getRoot())
                .toAbsolutePath()
                .normalize();
        try {
            Files.createDirectories(root);
            log.info("File storage root: {}", root);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot create storage root " + root, ex);
        }
    }

    @Override
    public String store(InputStream content, String storageKey) {
        Path target = resolve(storageKey);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
            return storageKey;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store file " + storageKey, ex);
        }
    }

    @Override
    public InputStream read(String storageKey) {
        Path source = resolve(storageKey);
        try {
            return Files.newInputStream(source);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read file " + storageKey, ex);
        }
    }

    @Override
    public void replace(InputStream content, String storageKey) {
        Path target = resolve(storageKey);
        Path temporary = null;
        try {
            temporary = Files.createTempFile(target.getParent(), ".replace-", ".tmp");
            Files.copy(content, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to replace file " + storageKey, ex);
        } finally {
            deleteTemporary(temporary);
        }
    }

    @Override
    public void archiveRecording(String storageKey) {
        Path source = resolve(storageKey);
        Path temporary = null;
        try {
            try (BufferedInputStream original = new BufferedInputStream(Files.newInputStream(source))) {
                // If a database transaction rolled back after the file move, retry without recompressing.
                if (hasGzipHeader(original)) {
                    return;
                }
                temporary = Files.createTempFile(source.getParent(), ".recording-", ".gzip.tmp");
                try (var compressed = new GZIPOutputStream(Files.newOutputStream(temporary))) {
                    original.transferTo(compressed);
                }
            }
            Files.move(temporary, source, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to archive recording " + storageKey, ex);
        } finally {
            deleteTemporary(temporary);
        }
    }

    private void deleteTemporary(Path temporary) {
        if (temporary != null) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException ex) {
                log.warn("Could not remove temporary file {}", temporary, ex);
            }
        }
    }

    @Override
    public InputStream readRecording(String storageKey) {
        BufferedInputStream stream = new BufferedInputStream(read(storageKey));
        try {
            return hasGzipHeader(stream) ? new GZIPInputStream(stream) : stream;
        } catch (IOException ex) {
            try {
                stream.close();
            } catch (IOException closeError) {
                ex.addSuppressed(closeError);
            }
            throw new IllegalStateException("Failed to open recording " + storageKey, ex);
        }
    }

    private boolean hasGzipHeader(BufferedInputStream stream) throws IOException {
        stream.mark(2);
        boolean gzip = stream.read() == 0x1f && stream.read() == 0x8b;
        stream.reset();
        return gzip;
    }

    @Override
    public boolean exists(String storageKey) {
        return Files.exists(resolve(storageKey));
    }

    @Override
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException ex) {
            log.warn("Failed to delete file {}: {}", storageKey, ex.getMessage());
        }
    }

    @Override
    public long size(String storageKey) {
        try {
            return Files.size(resolve(storageKey));
        } catch (IOException ex) {
            return 0L;
        }
    }

    @Override
    public String buildKey(Long tenantId, String category, String extension) {
        LocalDate today = LocalDate.now();
        String safeExtension = extension == null ? "bin" : extension.toLowerCase().replaceAll("[^a-z0-9]", "");
        return "%d/%s/%s/%s/%s.%s".formatted(
                tenantId,
                category.toLowerCase(),
                today.format(YEAR),
                today.format(MONTH),
                UUID.randomUUID().toString().replace("-", ""),
                safeExtension.isEmpty() ? "bin" : safeExtension);
    }

    @Override
    public String providerName() {
        return "local-disk";
    }

    /** Guards against path traversal: the resolved path must stay under the root. */
    private Path resolve(String storageKey) {
        Path resolved = root.resolve(storageKey).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Illegal storage key: " + storageKey);
        }
        return resolved;
    }
}
