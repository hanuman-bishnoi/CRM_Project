package com.agency.crm.patient.repository;

import com.agency.crm.patient.entity.Patient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long>,
        JpaSpecificationExecutor<Patient> {

    Optional<Patient> findByIdAndDeletedAtIsNull(Long id);

    Optional<Patient> findByPatientCodeAndDeletedAtIsNull(String patientCode);

    Optional<Patient> findByPhoneAndDeletedAtIsNull(String phone);

    Optional<Patient> findByLeadIdAndDeletedAtIsNull(Long leadId);

    boolean existsByPhoneAndDeletedAtIsNull(String phone);

    boolean existsByPatientCodeAndDeletedAtIsNull(String patientCode);

    Page<Patient> findByDeletedAtIsNull(Pageable pageable);

    List<Patient> findByChronicTrueAndStatusAndDeletedAtIsNull(Patient.Status status);

    long countByStatusAndDeletedAtIsNull(Patient.Status status);

    @Query("select count(p) from Patient p where p.deletedAt is null and p.createdAt between :from and :to")
    long countCreatedBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Modifying
    @Query("""
           update Patient p
              set p.totalOrders = p.totalOrders + 1,
                  p.lifetimeValue = p.lifetimeValue + :orderValue,
                  p.lastOrderAt = :orderedAt
            where p.id = :id
           """)
    void recordOrder(@Param("id") Long id,
                     @Param("orderValue") BigDecimal orderValue,
                     @Param("orderedAt") Instant orderedAt);
}
