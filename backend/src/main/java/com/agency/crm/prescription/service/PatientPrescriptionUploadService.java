package com.agency.crm.prescription.service;

import com.agency.crm.common.crypto.CryptoService;
import com.agency.crm.common.exception.ApiException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.RateLimiter;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.service.PatientService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.OffsetDateTime;

@Service
@RequiredArgsConstructor
public class PatientPrescriptionUploadService {
    private final JdbcClient jdbc;
    private final CryptoService crypto;
    private final PatientService patients;
    private final PrescriptionService prescriptions;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate transactions;

    @Transactional
    public UploadLink issue(Long patientId) {
        var patient = patients.getAccessibleEntity(patientId);
        if (patient.getStatus() != Patient.Status.ACTIVE) throw unavailable();

        String token = crypto.randomToken(32);
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(30);
        jdbc.sql("""
                insert into patient_prescription_upload_links (token_hash, tenant_id, patient_id, issued_by, expires_at)
                values (:hash, :tenant, :patient, :user, :expires)
                """).param("hash", crypto.sha256Hex(token))
                .param("tenant", TenantContext.require()).param("patient", patientId)
                .param("user", SecurityUtils.requireUserId()).param("expires", expiresAt).update();
        return new UploadLink(token, expiresAt);
    }

    public void redeem(String token, String remoteAddress, MultipartFile file) {
        if (!rateLimiter.allow("crm:rl:prescription-upload:" + crypto.sha256Hex(remoteAddress), 20, Duration.ofMinutes(1))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "UPLOAD_RATE_LIMIT", "Please wait before trying again");
        }
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) throw unavailable();
        String hash = crypto.sha256Hex(token);
        Long tenant = jdbc.sql("""
                select l.tenant_id from patient_prescription_upload_links l
                join tenants t on t.id = l.tenant_id
                where l.token_hash = :hash and l.redeemed_at is null and l.expires_at > now() and t.deleted_at is null
                  and t.status in ('ACTIVE', 'TRIAL')
                """).param("hash", hash).query(Long.class).optional().orElseThrow(this::unavailable);
        TenantContext.runWith(tenant, () -> transactions.executeWithoutResult(transaction -> {
            Long patientId = jdbc.sql("""
                    update patient_prescription_upload_links set redeemed_at = now()
                    where tenant_id = :tenant and token_hash = :hash and redeemed_at is null and expires_at > now()
                    returning patient_id
                    """).param("tenant", tenant).param("hash", hash).query(Long.class).optional().orElseThrow(this::unavailable);
            prescriptions.uploadFromPatientLink(patientId, file);
        }));
    }

    private NotFoundException unavailable() {
        return new NotFoundException("This prescription upload link is invalid, expired or already used");
    }

    public record UploadLink(String token, OffsetDateTime expiresAt) {}
}
