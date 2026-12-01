package com.agency.crm.organization.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "branches")
@Getter
@Setter
public class Branch extends TenantEntity {

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "address_line1", length = 200)
    private String addressLine1;

    @Column(name = "address_line2", length = 200)
    private String addressLine2;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "state_code", length = 2)
    private String stateCode;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "gstin", length = 15)
    private String gstin;

    @Column(name = "drug_license_no", length = 60)
    private String drugLicenseNo;

    @Column(name = "head_user_id")
    private Long headUserId;

    /** Comma separated CIDR or IP list for clock-in IP restriction. */
    @Column(name = "allowed_ips", length = 500)
    private String allowedIps;

    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "geofence_meters")
    private Integer geofenceMeters;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
