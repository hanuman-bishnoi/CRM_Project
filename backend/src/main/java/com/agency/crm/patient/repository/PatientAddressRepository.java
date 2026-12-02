package com.agency.crm.patient.repository;

import com.agency.crm.patient.entity.PatientAddress;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PatientAddressRepository extends JpaRepository<PatientAddress, Long> {

    Optional<PatientAddress> findByIdAndDeletedAtIsNull(Long id);

    List<PatientAddress> findByPatientIdAndDeletedAtIsNullOrderByDefaultAddressDescIdAsc(Long patientId);

    Optional<PatientAddress> findFirstByPatientIdAndDefaultAddressTrueAndDeletedAtIsNull(Long patientId);

    long countByPatientIdAndDeletedAtIsNull(Long patientId);
}
