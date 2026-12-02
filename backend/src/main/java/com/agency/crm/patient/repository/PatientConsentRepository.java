package com.agency.crm.patient.repository;

import com.agency.crm.patient.entity.PatientConsent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PatientConsentRepository extends JpaRepository<PatientConsent, Long> {

    Optional<PatientConsent> findByIdAndDeletedAtIsNull(Long id);

    List<PatientConsent> findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long patientId);

    Optional<PatientConsent> findFirstByPatientIdAndConsentTypeAndDeletedAtIsNullOrderByCreatedAtDesc(
            Long patientId, PatientConsent.ConsentType consentType);
}
