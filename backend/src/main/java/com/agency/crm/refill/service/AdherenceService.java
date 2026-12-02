package com.agency.crm.refill.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.refill.dto.RefillDtos.AdherenceRequest;
import com.agency.crm.refill.dto.RefillDtos.AdherenceResponse;
import com.agency.crm.refill.entity.AdherenceLog;
import com.agency.crm.refill.repository.AdherenceLogRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Adherence checks: is the patient actually taking what they ordered? Health data, so reads are audited. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdherenceService {

    private final AdherenceLogRepository adherenceRepository;
    private final MedicineRepository medicineRepository;
    private final PatientService patientService;
    private final RefillService refillService;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;

    public List<AdherenceResponse> history(Long patientId) {
        Patient patient = patientService.getEntity(patientId);
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());
        auditService.recordSensitive("Patient", patientId, AuditLog.Action.VIEW_SENSITIVE,
                "Viewed adherence history");
        List<AdherenceLog> logs = adherenceRepository
                .findByPatientIdAndDeletedAtIsNullOrderByCheckDateDesc(patientId);

        Map<Long, Medicine> medicines = medicineRepository
                .findAllById(logs.stream().map(AdherenceLog::getMedicineId)
                        .filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Medicine::getId, Function.identity()));
        return logs.stream().map(log -> toResponse(log, medicines.get(log.getMedicineId()))).toList();
    }

    @Transactional
    public AdherenceResponse record(Long patientId, AdherenceRequest request) {
        Patient patient = patientService.getEntity(patientId);
        dataScopeResolver.assertCanAccessOwner(patient.getAssignedTo());

        AdherenceLog.Level level;
        try {
            level = AdherenceLog.Level.valueOf(request.level().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_LEVEL", "Unknown adherence level: " + request.level());
        }
        AdherenceLog.ReasonCode reason = null;
        if (request.reasonCode() != null && !request.reasonCode().isBlank()) {
            try {
                reason = AdherenceLog.ReasonCode.valueOf(request.reasonCode().trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new BusinessRuleException("INVALID_REASON", "Unknown reason: " + request.reasonCode());
            }
        }

        AdherenceLog log = new AdherenceLog();
        log.setPatientId(patientId);
        log.setRefillScheduleId(request.refillScheduleId());
        log.setMedicineId(request.medicineId());
        log.setCheckDate(request.checkDate() == null ? LocalDate.now() : request.checkDate());
        log.setLevel(level);
        log.setDosesMissed(request.dosesMissed());
        log.setReasonCode(reason);
        log.setNotes(request.notes());
        log.setRecordedBy(SecurityUtils.currentUserId());
        AdherenceLog saved = adherenceRepository.save(log);

        // A patient who has stopped the medicine should stop getting refill calls for it.
        if (level == AdherenceLog.Level.STOPPED && request.refillScheduleId() != null) {
            refillService.stop(request.refillScheduleId(), "Patient stopped the medicine"
                    + (reason == null ? "" : " (" + reason.name().toLowerCase().replace('_', ' ') + ")"));
        }
        auditService.record("AdherenceLog", saved.getId(), AuditLog.Action.CREATE,
                "Adherence " + level + " recorded for patient " + patientId);
        Medicine medicine = saved.getMedicineId() == null ? null
                : medicineRepository.findById(saved.getMedicineId()).orElse(null);
        return toResponse(saved, medicine);
    }

    private AdherenceResponse toResponse(AdherenceLog log, Medicine medicine) {
        return new AdherenceResponse(log.getId(), log.getPatientId(), log.getRefillScheduleId(),
                log.getMedicineId(), medicine == null ? null : medicine.getBrandName(),
                log.getCheckDate(), log.getLevel().name(), log.getDosesMissed(),
                log.getReasonCode() == null ? null : log.getReasonCode().name(), log.getNotes(),
                log.getRecordedBy(), log.getCreatedAt());
    }
}
