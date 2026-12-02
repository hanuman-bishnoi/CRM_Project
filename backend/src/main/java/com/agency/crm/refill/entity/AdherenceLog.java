package com.agency.crm.refill.entity;

import com.agency.crm.common.crypto.AesStringConverter;
import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** A check on whether the patient is actually taking the medicine. Health data, so notes are encrypted. */
@Entity
@Table(name = "adherence_logs")
@Getter
@Setter
public class AdherenceLog extends TenantEntity {

    public enum Level { GOOD, PARTIAL, POOR, STOPPED, UNKNOWN }

    public enum ReasonCode { FORGOT, SIDE_EFFECTS, COST, FELT_BETTER, DOCTOR_CHANGED, UNAVAILABLE, OTHER }

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "refill_schedule_id")
    private Long refillScheduleId;

    @Column(name = "medicine_id")
    private Long medicineId;

    @Column(name = "check_date", nullable = false)
    private LocalDate checkDate = LocalDate.now();

    @Enumerated(EnumType.STRING)
    @Column(name = "adherence_level", nullable = false, length = 20)
    private Level level = Level.GOOD;

    @Column(name = "doses_missed")
    private Integer dosesMissed;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", length = 30)
    private ReasonCode reasonCode;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "notes_enc", columnDefinition = "text")
    private String notes;

    @Column(name = "recorded_by")
    private Long recordedBy;
}
