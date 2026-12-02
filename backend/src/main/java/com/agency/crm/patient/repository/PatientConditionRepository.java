package com.agency.crm.patient.repository;

import com.agency.crm.patient.entity.PatientCondition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PatientConditionRepository extends JpaRepository<PatientCondition, Long> {

    Optional<PatientCondition> findByIdAndDeletedAtIsNull(Long id);

    List<PatientCondition> findByPatientIdAndDeletedAtIsNullOrderByDiagnosedOnDesc(Long patientId);

    List<PatientCondition> findByPatientIdAndActiveTrueAndDeletedAtIsNull(Long patientId);
}
