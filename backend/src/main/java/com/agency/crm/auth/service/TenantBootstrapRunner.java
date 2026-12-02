package com.agency.crm.auth.service;

import com.agency.crm.auth.dto.UserDtos;
import com.agency.crm.common.config.CrmProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
@RequiredArgsConstructor
@Slf4j
public class TenantBootstrapRunner implements ApplicationRunner {

    private final CrmProperties properties;
    private final JdbcClient jdbc;
    private final PasswordEncoder passwordEncoder;

    @Value("${crm.bootstrap.admin-email:}")
    private String email;

    @Value("${crm.bootstrap.admin-phone:}")
    private String phone;

    @Value("${crm.bootstrap.admin-password:}")
    private String password;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (email.isEmpty() && phone.isEmpty() && password.isEmpty()) {
            return;
        }

        // Serialize bootstrap when multiple instances use the same database.
        long tenantId = jdbc.sql("""
                select id from tenants
                where lower(code) = lower(:code) and deleted_at is null and status in ('ACTIVE', 'TRIAL')
                for update
                """)
                .param("code", properties.getTenant().getDefaultCode())
                .query(Long.class).optional()
                .orElseThrow(() -> new IllegalStateException("Bootstrap requires a usable default tenant"));

        long roleId = jdbc.sql("""
                select id from roles where tenant_id = :tenantId and code = 'ADMIN'
                  and is_system and deleted_at is null
                """)
                .param("tenantId", tenantId)
                .query(Long.class).optional()
                .orElseThrow(() -> new IllegalStateException("Default tenant is missing its system ADMIN role"));

        boolean adminExists = jdbc.sql("""
                select exists (select 1 from users where tenant_id = :tenantId
                    and role_id = :roleId and deleted_at is null)
                """)
                .param("tenantId", tenantId).param("roleId", roleId)
                .query(Boolean.class).single();
        if (adminExists) {
            return;
        }

        String normalizedEmail = email.strip().toLowerCase(Locale.ROOT);
        String normalizedPhone = phone.strip();
        if (normalizedEmail.length() > 150 || !normalizedEmail.matches("[^\\s@]+@[^\\s@]+")
                || !normalizedPhone.matches(UserDtos.PHONE_REGEX)) {
            throw new IllegalStateException("Bootstrap requires a valid admin email and mobile number");
        }
        if (!PasswordPolicy.isAcceptable(password) || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Bootstrap admin password must meet the CRM password policy");
        }

        int inserted = jdbc.sql("""
                insert into users (tenant_id, name, email, phone, password_hash, role_id, must_change_password)
                values (:tenantId, 'Administrator', :email, :phone, :hash, :roleId, true)
                on conflict do nothing
                """)
                .param("tenantId", tenantId).param("roleId", roleId)
                .param("email", normalizedEmail).param("phone", normalizedPhone)
                .param("hash", passwordEncoder.encode(password))
                .update();
        if (inserted == 0) {
            throw new IllegalStateException("Bootstrap admin email or mobile number already belongs to a user");
        }
        log.info("Created the initial administrator for tenant {}", tenantId);
    }
}
