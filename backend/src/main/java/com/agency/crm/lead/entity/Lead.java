package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "leads")
@Getter
@Setter
public class Lead extends TenantEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "phone", nullable = false, length = 20)
    private String phone;

    @Column(name = "alt_phone", length = 20)
    private String altPhone;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "source_id")
    private Long sourceId;

    @Column(name = "status_id", nullable = false)
    private Long statusId;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "team_id")
    private Long teamId;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "address", length = 300)
    private String address;

    @Column(name = "requirement", columnDefinition = "text")
    private String requirement;

    @Column(name = "budget", precision = 14, scale = 2)
    private BigDecimal budget;

    @Column(name = "score", nullable = false)
    private int score = 0;

    @Column(name = "next_follow_up_at")
    private Instant nextFollowUpAt;

    @Column(name = "last_contacted_at")
    private Instant lastContactedAt;

    @Column(name = "converted_at")
    private Instant convertedAt;

    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "lost_reason", length = 200)
    private String lostReason;

    @Column(name = "import_batch_id")
    private Long importBatchId;

    @Column(name = "duplicate_kept", nullable = false)
    private boolean duplicateKept;

    @Column(name = "merged_into_id")
    private Long mergedIntoId;

    public boolean isConverted() {
        return convertedAt != null;
    }
}
