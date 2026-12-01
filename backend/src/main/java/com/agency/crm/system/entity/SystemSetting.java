package com.agency.crm.system.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "system_settings")
@Getter
@Setter
public class SystemSetting extends TenantEntity {

    public enum ValueType { STRING, NUMBER, BOOLEAN, JSON, TIME, DATE }

    @Column(name = "setting_key", nullable = false, length = 100)
    private String settingKey;

    @Column(name = "setting_value", columnDefinition = "text")
    private String settingValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "value_type", nullable = false, length = 20)
    private ValueType valueType = ValueType.STRING;

    @Column(name = "category", nullable = false, length = 40)
    private String category = "GENERAL";

    @Column(name = "label", length = 160)
    private String label;

    @Column(name = "description", length = 400)
    private String description;

    @Column(name = "is_editable", nullable = false)
    private boolean editable = true;

    @Column(name = "is_secret", nullable = false)
    private boolean secret = false;
}
