package com.agency.crm.common.tenant;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TenantService {

    private final TenantRepository tenantRepository;
    private final CrmProperties properties;

    public Tenant getById(Long id) {
        return tenantRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Tenant", id));
    }

    @Cacheable(cacheNames = "tenantByCode", key = "#code", unless = "#result == null")
    public Optional<Tenant> findByCode(String code) {
        return tenantRepository.findByCodeIgnoreCaseAndDeletedAtIsNull(code);
    }

    public Optional<Tenant> findByDomain(String domain) {
        return tenantRepository.findByDomainIgnoreCaseAndDeletedAtIsNull(domain);
    }

    public Tenant getDefaultTenant() {
        return findByCode(properties.getTenant().getDefaultCode())
                .orElseThrow(() -> new IllegalStateException(
                        "Default tenant '" + properties.getTenant().getDefaultCode() + "' is missing"));
    }

    /** Tenants that background jobs should run for. */
    public List<Tenant> listRunnableTenants() {
        return tenantRepository.findByStatusInAndDeletedAtIsNull(
                List.of(Tenant.Status.ACTIVE, Tenant.Status.TRIAL));
    }

    @Transactional
    public Tenant save(Tenant tenant) {
        return tenantRepository.save(tenant);
    }
}
