package com.agency.crm.auth.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.common.crypto.CryptoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * TOTP (RFC 6238) for authenticator-app 2FA. No SMS OTP, per blueprint module 1.
 *
 * <p>Implemented directly on {@code javax.crypto} so the project needs no extra
 * dependency. Codes are 6 digits on a 30 second step, and one step either side
 * is accepted for clock drift.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int DIGITS = 6;
    private static final int STEP_SECONDS = 30;
    private static final int DRIFT_STEPS = 1;
    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    private static final String CHALLENGE_PREFIX = "auth:2fa:challenge:";

    private final CryptoService cryptoService;
    private final StringRedisTemplate redis;

    /** New base32 secret for the QR code. */
    public String generateSecret() {
        byte[] buffer = new byte[20];
        cryptoService.random().nextBytes(buffer);
        return base32Encode(buffer);
    }

    public String buildOtpAuthUri(String issuer, String accountName, String secret) {
        return "otpauth://totp/%s:%s?secret=%s&issuer=%s&algorithm=SHA1&digits=%d&period=%d".formatted(
                urlEncode(issuer), urlEncode(accountName), secret, urlEncode(issuer), DIGITS, STEP_SECONDS);
    }

    public List<String> generateBackupCodes(int count) {
        List<String> codes = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            byte[] buffer = new byte[5];
            cryptoService.random().nextBytes(buffer);
            codes.add(base32Encode(buffer).substring(0, 8));
        }
        return codes;
    }

    public boolean verifyCode(User user, String code) {
        if (user.getTwoFactorSecret() == null || code == null) {
            return false;
        }
        String secret = cryptoService.decrypt(user.getTwoFactorSecret());
        if (verifyAgainstSecret(secret, code)) {
            return true;
        }
        return consumeBackupCode(user, code);
    }

    public boolean verifyAgainstSecret(String secret, String code) {
        if (secret == null || code == null || !code.matches("\\d{6}")) {
            return false;
        }
        long currentStep = System.currentTimeMillis() / 1000L / STEP_SECONDS;
        for (long offset = -DRIFT_STEPS; offset <= DRIFT_STEPS; offset++) {
            if (code.equals(generateCode(secret, currentStep + offset))) {
                return true;
            }
        }
        return false;
    }

    private boolean consumeBackupCode(User user, String code) {
        if (user.getTwoFactorBackupCodes() == null || user.getTwoFactorBackupCodes().isBlank()) {
            return false;
        }
        String stored = cryptoService.decrypt(user.getTwoFactorBackupCodes());
        List<String> remaining = new ArrayList<>(Arrays.asList(stored.split(",")));
        boolean matched = remaining.removeIf(candidate -> candidate.equalsIgnoreCase(code.trim()));
        if (matched) {
            user.setTwoFactorBackupCodes(cryptoService.encrypt(String.join(",", remaining)));
            log.info("Backup code used for user {}; {} codes left", user.getId(), remaining.size());
        }
        return matched;
    }

    String generateCode(String base32Secret, long step) {
        try {
            byte[] key = base32Decode(base32Secret);
            byte[] data = ByteBuffer.allocate(8).putLong(step).array();

            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);

            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);

            int otp = binary % (int) Math.pow(10, DIGITS);
            return String.format("%0" + DIGITS + "d", otp);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("TOTP generation failed", ex);
        }
    }

    // --------------------------------------------------------- challenge flow

    /** After a correct password, the client gets a short-lived challenge token. */
    public String issueChallenge(Long userId) {
        String challenge = cryptoService.randomToken(24);
        redis.opsForValue().set(CHALLENGE_PREFIX + challenge, String.valueOf(userId), CHALLENGE_TTL);
        return challenge;
    }

    public Optional<Long> consumeChallenge(String challenge) {
        if (challenge == null || challenge.isBlank()) {
            return Optional.empty();
        }
        String key = CHALLENGE_PREFIX + challenge;
        String userId = redis.opsForValue().get(key);
        if (userId == null) {
            return Optional.empty();
        }
        redis.delete(key);
        return Optional.of(Long.valueOf(userId));
    }

    // ------------------------------------------------------------- base32

    private String base32Encode(byte[] data) {
        StringBuilder output = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte value : data) {
            buffer = (buffer << 8) | (value & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                output.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            output.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return output.toString();
    }

    private byte[] base32Decode(String encoded) {
        String normalised = encoded.trim().replace("=", "").toUpperCase();
        int buffer = 0;
        int bitsLeft = 0;
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        for (char character : normalised.toCharArray()) {
            int index = BASE32_ALPHABET.indexOf(character);
            if (index < 0) {
                continue;
            }
            buffer = (buffer << 5) | index;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output.write((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return output.toByteArray();
    }

    private String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }
}
