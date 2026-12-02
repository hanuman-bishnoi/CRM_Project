package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "manufacturers")
@Getter
@Setter
public class Manufacturer extends TenantEntity {

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Column(name = "code", length = 40)
    private String code;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "license_no", length = 60)
    private String licenseNo;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
