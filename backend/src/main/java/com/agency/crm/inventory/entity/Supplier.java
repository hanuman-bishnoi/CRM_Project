package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "suppliers")
@Getter
@Setter
public class Supplier extends TenantEntity {

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "contact_person", length = 120)
    private String contactPerson;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "alt_phone", length = 20)
    private String altPhone;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "gstin", length = 15)
    private String gstin;

    @Column(name = "pan", length = 10)
    private String pan;

    @Column(name = "drug_license_no", length = 60)
    private String drugLicenseNo;

    /** A supplier whose drug licence has lapsed should not be purchased from. */
    @Column(name = "license_expiry")
    private LocalDate licenseExpiry;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "state_code", length = 2)
    private String stateCode;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "payment_terms", length = 100)
    private String paymentTerms;

    @Column(name = "credit_days", nullable = false)
    private int creditDays = 0;

    @Column(name = "rating", precision = 3, scale = 1)
    private BigDecimal rating;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    public boolean isLicenceValid() {
        return licenseExpiry == null || !licenseExpiry.isBefore(LocalDate.now());
    }
}
