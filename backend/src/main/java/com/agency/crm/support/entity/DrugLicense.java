package com.agency.crm.support.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** A licence or registration with an expiry date, such as the drug licence or GST certificate. */
@Entity
@Table(name = "drug_licenses")
@Getter
@Setter
public class DrugLicense extends TenantEntity {

    public enum LicenseType {
        RETAIL_20, WHOLESALE_21, RETAIL_20B, WHOLESALE_21B, GST_REGISTRATION,
        SHOP_ESTABLISHMENT, FSSAI, PHARMACIST_REGISTRATION, OTHER
    }

    public enum Status { ACTIVE, EXPIRING_SOON, EXPIRED, SUSPENDED, CANCELLED, RENEWAL_PENDING }

    @Enumerated(EnumType.STRING)
    @Column(name = "license_type", nullable = false, length = 30)
    private LicenseType licenseType;

    @Column(name = "license_no", nullable = false, length = 80)
    private String licenseNo;

    @Column(name = "holder_name", nullable = false, length = 200)
    private String holderName;

    @Column(name = "issuing_authority", length = 200)
    private String issuingAuthority;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "pharmacist_user_id")
    private Long pharmacistUserId;

    @Column(name = "pharmacist_reg_no", length = 60)
    private String pharmacistRegNo;

    @Column(name = "premises_address", length = 400)
    private String premisesAddress;

    @Column(name = "issued_on")
    private LocalDate issuedOn;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_till", nullable = false)
    private LocalDate validTill;

    @Column(name = "renewal_applied_on")
    private LocalDate renewalAppliedOn;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    @Column(name = "file_id")
    private Long fileId;

    @Column(name = "alert_days_before", nullable = false)
    private int alertDaysBefore = 60;

    @Column(name = "last_alert_sent_on")
    private LocalDate lastAlertSentOn;

    @Column(name = "notes", length = 400)
    private String notes;
}
