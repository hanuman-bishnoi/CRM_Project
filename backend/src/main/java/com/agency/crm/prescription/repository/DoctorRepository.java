package com.agency.crm.prescription.repository;

import com.agency.crm.prescription.entity.Doctor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {

    Optional<Doctor> findByIdAndDeletedAtIsNull(Long id);

    Optional<Doctor> findByRegistrationNoAndDeletedAtIsNull(String registrationNo);

    Optional<Doctor> findByUserIdAndDeletedAtIsNull(Long userId);

    Page<Doctor> findByDeletedAtIsNull(Pageable pageable);

    List<Doctor> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    List<Doctor> findByCanEPrescribeTrueAndActiveTrueAndDeletedAtIsNull();

    boolean existsByRegistrationNoAndDeletedAtIsNull(String registrationNo);
}
