package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** A B2B or retail customer for the sales side (blueprint module 5). */
@Entity
@Table(name = "customers")
@Getter
@Setter
public class Customer extends TenantEntity {

    public enum CustomerType {
        INDIVIDUAL, BUSINESS, HOSPITAL, CLINIC, PHARMACY, DISTRIBUTOR
    }

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "customer_type", nullable = false, length = 20)
    private CustomerType customerType = CustomerType.INDIVIDUAL;

    @Column(name = "phone", nullable = false, length = 20)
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

    @Column(name = "billing_address", length = 300)
    private String billingAddress;

    @Column(name = "shipping_address", length = 300)
    private String shippingAddress;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "state_code", length = 2)
    private String stateCode;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "credit_limit", precision = 14, scale = 2)
    private BigDecimal creditLimit = BigDecimal.ZERO;

    @Column(name = "credit_days", nullable = false)
    private int creditDays = 0;

    @Column(name = "owner_id")
    private Long ownerId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
