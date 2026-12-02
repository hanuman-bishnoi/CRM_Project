package com.agency.crm.common.crypto;

import com.agency.crm.common.config.CrmProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;

/** AES-256-GCM for column encryption, plus the hashes used for tokens and fingerprints. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CryptoService {

    private static final String PREFIX = "enc:v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final byte[] FILE_HEADER = "CRMENC1".getBytes(StandardCharsets.US_ASCII);

    private final CrmProperties properties;
    private final SecureRandom random = new SecureRandom();
    private SecretKey key;

    @PostConstruct
    void init() {
        String configured = properties.getCrypto().getAesKey();
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException(
                    "crm.crypto.aes-key is required. Generate one with: openssl rand -base64 32");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(configured.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("crm.crypto.aes-key must be base64 encoded", ex);
        }
        if (decoded.length != 32) {
            throw new IllegalStateException(
                    "crm.crypto.aes-key must decode to exactly 32 bytes (AES-256), got " + decoded.length);
        }
        this.key = new SecretKeySpec(decoded, "AES");
        CryptoHolder.register(this);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty() || plaintext.startsWith(PREFIX)) {
            return plaintext;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            byte[] combined = ByteBuffer.allocate(iv.length + ciphertext.length)
                    .put(iv)
                    .put(ciphertext)
                    .array();
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Column encryption failed", ex);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || stored.isEmpty()) {
            return stored;
        }
        if (!stored.startsWith(PREFIX)) {
            // Pre-encryption row (or a value written outside the app). Return as-is.
            return stored;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            ByteBuffer buffer = ByteBuffer.wrap(combined);
            byte[] iv = new byte[IV_LENGTH];
            buffer.get(iv);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            log.error("Column decryption failed. Check that CRYPTO_AES_KEY matches the key used to write this row.");
            throw new IllegalStateException("Column decryption failed", ex);
        }
    }

    public int sealedFileOverhead() {
        return FILE_HEADER.length + IV_LENGTH + TAG_BITS / Byte.SIZE;
    }

    public boolean isSealedFile(byte[] content) {
        return content.length >= FILE_HEADER.length
                && Arrays.equals(content, 0, FILE_HEADER.length, FILE_HEADER, 0, FILE_HEADER.length);
    }

    public byte[] sealFile(byte[] plaintext, String storageKey) {
        byte[] iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        try {
            return ByteBuffer.allocate(plaintext.length + sealedFileOverhead())
                    .put(FILE_HEADER)
                    .put(iv)
                    .put(fileCipher(Cipher.ENCRYPT_MODE, iv, storageKey).doFinal(plaintext))
                    .array();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("File encryption failed", ex);
        }
    }

    public byte[] openFile(byte[] content, String storageKey) {
        if (content.length < sealedFileOverhead() || !isSealedFile(content)) {
            throw new IllegalStateException("Invalid encrypted file header");
        }
        int ciphertextOffset = FILE_HEADER.length + IV_LENGTH;
        byte[] iv = Arrays.copyOfRange(content, FILE_HEADER.length, ciphertextOffset);
        try {
            return fileCipher(Cipher.DECRYPT_MODE, iv, storageKey)
                    .doFinal(content, ciphertextOffset, content.length - ciphertextOffset);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Encrypted file failed authentication", ex);
        }
    }

    private Cipher fileCipher(int mode, byte[] iv, String storageKey) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
        cipher.updateAAD(FILE_HEADER);
        cipher.updateAAD(storageKey.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    /** SHA-256 hex, used for reset tokens and device fingerprints. */
    public String sha256Hex(String value) {
        return sha256Hex(value.getBytes(StandardCharsets.UTF_8));
    }

    public String sha256Hex(byte[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    /** URL-safe random token for password reset links and one-time consult links. */
    public String randomToken(int bytes) {
        byte[] buffer = new byte[bytes];
        random.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    public SecureRandom random() {
        return random;
    }
}
