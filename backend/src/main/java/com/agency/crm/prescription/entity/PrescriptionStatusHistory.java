package com.agency.crm.prescription.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Uploaded to Under review to Approved / Rejected to Expired (blueprint module 12). */
@Entity
@Table(name = "prescription_status_history")
@Getter
@Setter
public class PrescriptionStatusHistory extends TenantEntity {

    @Column(name = "prescription_id", nullable = false)
    private Long prescriptionId;

    @Column(name = "from_status", length = 20)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 20)
    private String toStatus;

    @Column(name = "changed_by")
    private Long changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();

    @Column(name = "note", length = 400)
    private String note;

    public static PrescriptionStatusHistory of(Long prescriptionId, String from, String to,
                                               Long changedBy, String note) {
        PrescriptionStatusHistory history = new PrescriptionStatusHistory();
        history.setPrescriptionId(prescriptionId);
        history.setFromStatus(from);
        history.setToStatus(to);
        history.setChangedBy(changedBy);
        history.setNote(note);
        return history;
    }
}
