package com.agency.crm.patient.repository;

import com.agency.crm.patient.entity.PatientFamilyMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PatientFamilyMemberRepository extends JpaRepository<PatientFamilyMember, Long> {

    Optional<PatientFamilyMember> findByIdAndDeletedAtIsNull(Long id);

    List<PatientFamilyMember> findByPatientIdAndDeletedAtIsNullOrderByNameAsc(Long patientId);
}
