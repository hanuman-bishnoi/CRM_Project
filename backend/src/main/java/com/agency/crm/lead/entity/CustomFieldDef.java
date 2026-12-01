package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Tenant-defined extra fields for leads, patients, orders and more. */
@Entity
@Table(name = "custom_field_defs")
@Getter
@Setter
public class CustomFieldDef extends TenantEntity {

    public enum EntityType { LEAD, CUSTOMER, PATIENT, DEAL, ORDER, EMPLOYEE, TASK }

    public enum FieldType {
        TEXT, TEXTAREA, NUMBER, DECIMAL, DATE, DATETIME, BOOLEAN,
        SELECT, MULTI_SELECT, PHONE, EMAIL, URL
    }

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", nullable = false, length = 40)
    private EntityType entityType = EntityType.LEAD;

    @Column(name = "field_key", nullable = false, length = 60)
    private String fieldKey;

    @Column(name = "label", nullable = false, length = 120)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(name = "field_type", nullable = false, length = 20)
    private FieldType fieldType = FieldType.TEXT;

    /** JSON array of options for SELECT and MULTI_SELECT. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "options", columnDefinition = "jsonb")
    private String options;

    @Column(name = "is_required", nullable = false)
    private boolean required = false;

    @Column(name = "is_unique", nullable = false)
    private boolean unique = false;

    @Column(name = "show_in_list", nullable = false)
    private boolean showInList = false;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 100;

    @Column(name = "validation_regex", length = 200)
    private String validationRegex;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
