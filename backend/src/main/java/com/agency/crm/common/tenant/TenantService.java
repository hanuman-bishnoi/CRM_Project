package com.agency.crm.common.tenant;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.time.DateTimeException;
import java.time.ZoneId;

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

    public TenantProfile currentProfile() {
        return profile(getById(TenantContext.require()));
    }

    @Transactional
    @CacheEvict(cacheNames = "tenantByCode", allEntries = true)
    public TenantProfile updateProfile(ProfileUpdate request) {
        Tenant tenant = getById(TenantContext.require());
        try {
            ZoneId.of(request.timezone());
        } catch (DateTimeException ex) {
            throw new BusinessRuleException("TENANT_TIMEZONE", "Enter a valid time zone, such as Asia/Kolkata");
        }
        tenant.setName(request.name().strip());
        tenant.setLegalName(request.legalName());
        tenant.setGstin(request.gstin());
        tenant.setDrugLicenseNo(request.drugLicenseNo());
        tenant.setAddressLine1(request.addressLine1());
        tenant.setAddressLine2(request.addressLine2());
        tenant.setCity(request.city());
        tenant.setState(request.state());
        tenant.setStateCode(request.stateCode());
        tenant.setPincode(request.pincode());
        tenant.setPhone(request.phone());
        tenant.setEmail(request.email());
        tenant.setTimezone(request.timezone());
        return profile(tenant);
    }

    private TenantProfile profile(Tenant tenant) {
        return new TenantProfile(tenant.getId(), tenant.getCode(), tenant.getName(), tenant.getLegalName(),
                tenant.getGstin(), tenant.getDrugLicenseNo(), tenant.getAddressLine1(), tenant.getAddressLine2(),
                tenant.getCity(), tenant.getState(), tenant.getStateCode(), tenant.getPincode(), tenant.getPhone(),
                tenant.getEmail(), tenant.getTimezone(), tenant.getCurrency(), tenant.getStatus());
    }

    public record ProfileUpdate(@NotBlank @Size(max = 150) String name, @Size(max = 200) String legalName,
            @Size(max = 15) String gstin, @Size(max = 60) String drugLicenseNo,
            @Size(max = 200) String addressLine1, @Size(max = 200) String addressLine2, @Size(max = 80) String city,
            @Size(max = 80) String state, @Pattern(regexp = "[0-9]{2}") String stateCode,
            @Pattern(regexp = "[0-9]{6}") String pincode, @Size(max = 20) String phone,
            @Email @Size(max = 150) String email, @NotBlank @Size(max = 64) String timezone) {}

    public record TenantProfile(Long id, String code, String name, String legalName, String gstin, String drugLicenseNo,
            String addressLine1, String addressLine2, String city, String state, String stateCode, String pincode,
            String phone, String email, String timezone, String currency, Tenant.Status status) {}
}
