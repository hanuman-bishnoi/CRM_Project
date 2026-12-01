package com.agency.crm.common.tenant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TenantRepository extends JpaRepository<Tenant, Long> {

    Optional<Tenant> findByCodeIgnoreCaseAndDeletedAtIsNull(String code);

    Optional<Tenant> findByDomainIgnoreCaseAndDeletedAtIsNull(String domain);

    List<Tenant> findByStatusInAndDeletedAtIsNull(List<Tenant.Status> statuses);

    boolean existsByCodeIgnoreCase(String code);
}
