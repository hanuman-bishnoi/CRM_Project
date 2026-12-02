package com.agency.crm.patient.repository;

import com.agency.crm.patient.entity.PatientAllergy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PatientAllergyRepository extends JpaRepository<PatientAllergy, Long> {

    Optional<PatientAllergy> findByIdAndDeletedAtIsNull(Long id);

    List<PatientAllergy> findByPatientIdAndDeletedAtIsNullOrderBySeverityDesc(Long patientId);

    List<PatientAllergy> findByPatientIdAndActiveTrueAndDeletedAtIsNull(Long patientId);

    /** Allergy conflict check during prescription verification. */
    List<PatientAllergy> findByPatientIdAndSaltIdInAndActiveTrueAndDeletedAtIsNull(
            Long patientId, List<Long> saltIds);
}
