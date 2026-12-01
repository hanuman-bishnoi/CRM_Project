package com.agency.crm.common.domain;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.TenantId;

/**
 * Base class for every tenant-scoped table.
 *
 * <p>{@code @TenantId} makes Hibernate add {@code tenant_id = :current} to every
 * select, update and delete, and set it automatically on insert. The value comes
 * from {@link com.agency.crm.common.tenant.TenantIdentifierResolver}, which reads
 * {@link com.agency.crm.common.tenant.TenantContext}.
 *
 * <p>Native queries and views are NOT covered by this, so they must filter on
 * {@code tenant_id} themselves.
 */
@MappedSuperclass
@Getter
@Setter
public abstract class TenantEntity extends BaseEntity {

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;
}
