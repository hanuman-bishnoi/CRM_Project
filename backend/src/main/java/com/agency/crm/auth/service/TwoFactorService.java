package com.agency.crm.auth.service;

import com.agency.crm.auth.dto.AuthDtos.TwoFactorSetupResponse;
import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.crypto.CryptoService;
import com.agency.crm.common.exception.ApiException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Authenticator-app 2FA setup and teardown (blueprint module 1: no SMS OTP). */
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    private static final int BACKUP_CODE_COUNT = 8;

    private final UserRepository userRepository;
    private final TotpService totpService;
    private final CryptoService cryptoService;
    private final AuditService auditService;
    private final TenantService tenantService;

    @Transactional
    public TwoFactorSetupResponse startSetup(Long userId) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));

        String secret = totpService.generateSecret();
        List<String> backupCodes = totpService.generateBackupCodes(BACKUP_CODE_COUNT);

        // Stored encrypted but not yet enabled: enable() confirms the app works first.
        user.setTwoFactorSecret(cryptoService.encrypt(secret));
        user.setTwoFactorBackupCodes(cryptoService.encrypt(String.join(",", backupCodes)));
        user.setTwoFactorEnabled(false);
        userRepository.save(user);

        String issuer = Optional.ofNullable(TenantContext.get())
                .map(tenantService::getById)
                .map(Tenant::getName)
                .orElse("CRM");

        return new TwoFactorSetupResponse(secret,
                totpService.buildOtpAuthUri(issuer, user.getEmail(), secret), backupCodes);
    }

    @Transactional
    public void enable(Long userId, String code) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));
        if (user.getTwoFactorSecret() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_NOT_STARTED",
                    "Start the setup first to get a QR code");
        }
        String secret = cryptoService.decrypt(user.getTwoFactorSecret());
        if (!totpService.verifyAgainstSecret(secret, code)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_FAILED",
                    "That code is not valid. Check the time on your phone and try again.");
        }
        user.setTwoFactorEnabled(true);
        userRepository.save(user);
        auditService.record("User", userId, AuditLog.Action.UPDATE, "Two-factor authentication enabled");
    }

    @Transactional
    public void disable(Long userId, String code) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));
        if (!user.isTwoFactorEnabled()) {
            return;
        }
        if (!totpService.verifyCode(user, code)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_FAILED", "That code is not valid");
        }
        user.setTwoFactorEnabled(false);
        user.setTwoFactorSecret(null);
        user.setTwoFactorBackupCodes(null);
        userRepository.save(user);
        auditService.record("User", userId, AuditLog.Action.UPDATE, "Two-factor authentication disabled");
    }

    /** Admin escape hatch when a user loses their phone. */
    @Transactional
    public void resetByAdmin(Long userId) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));
        user.setTwoFactorEnabled(false);
        user.setTwoFactorSecret(null);
        user.setTwoFactorBackupCodes(null);
        userRepository.save(user);
        auditService.record("User", userId, AuditLog.Action.UPDATE, "Two-factor reset by admin");
    }
}
