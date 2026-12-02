package com.agency.crm.prescription.repository;

import com.agency.crm.prescription.entity.Prescription;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    Optional<Prescription> findByIdAndDeletedAtIsNull(Long id);

    Optional<Prescription> findByPrescriptionNoAndDeletedAtIsNull(String prescriptionNo);

    boolean existsByPrescriptionNoAndDeletedAtIsNull(String prescriptionNo);

    Page<Prescription> findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            Long patientId, Pageable pageable);

    List<Prescription> findByPatientIdAndStatusAndDeletedAtIsNull(
            Long patientId, Prescription.Status status);

    Page<Prescription> findByStatusAndDeletedAtIsNullOrderByCreatedAtAsc(
            Prescription.Status status, Pageable pageable);

    /** Pharmacist review queue, oldest first so nothing waits too long. */
    @Query("""
           select p from Prescription p
           where p.deletedAt is null and p.status in :statuses
           order by p.createdAt asc
           """)
    Page<Prescription> findQueue(@Param("statuses") List<Prescription.Status> statuses,
                                 Pageable pageable);

    /** The newest approved, still-valid prescription for a patient. */
    @Query("""
           select p from Prescription p
           where p.deletedAt is null and p.patientId = :patientId
             and p.status = :approved
             and (p.validTill is null or p.validTill >= :today)
           order by p.verifiedAt desc
           """)
    List<Prescription> findValidApproved(@Param("patientId") Long patientId,
                                         @Param("today") LocalDate today,
                                         @Param("approved") Prescription.Status approved);

    default List<Prescription> findValidApproved(Long patientId) {
        return findValidApproved(patientId, LocalDate.now(), Prescription.Status.APPROVED);
    }

    /** Approved prescriptions whose validity has lapsed, for the nightly job. */
    @Query("""
           select p from Prescription p
           where p.deletedAt is null and p.status = :approved
             and p.validTill is not null and p.validTill < :today
           """)
    List<Prescription> findNewlyExpired(@Param("today") LocalDate today,
                                        @Param("approved") Prescription.Status approved);

    default List<Prescription> findNewlyExpired(LocalDate today) {
        return findNewlyExpired(today, Prescription.Status.APPROVED);
    }

    long countByStatusAndDeletedAtIsNull(Prescription.Status status);

    @Query("""
           select count(p) from Prescription p
           where p.deletedAt is null and p.status in :statuses
           """)
    long countPending(@Param("statuses") List<Prescription.Status> statuses);

    @Query("""
           select count(p) from Prescription p
           where p.deletedAt is null and p.verifiedAt between :from and :to and p.status = :status
           """)
    long countVerifiedBetween(@Param("from") java.time.Instant from,
                              @Param("to") java.time.Instant to,
                              @Param("status") Prescription.Status status);
}
