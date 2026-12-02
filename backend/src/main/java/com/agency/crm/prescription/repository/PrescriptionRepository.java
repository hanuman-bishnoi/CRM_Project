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

    String SCOPED_STATUS = """
            from prescriptions r
            join patients p on p.tenant_id = r.tenant_id and p.id = r.patient_id
            where r.tenant_id = :tenant and r.deleted_at is null and p.deleted_at is null
              and r.status in (:statuses)
              and (p.assigned_to in (:owners) or (:unassigned and p.assigned_to is null)
                   or (:doctor and exists (
                       select 1 from appointments a join doctors d on d.tenant_id = a.tenant_id and d.id = a.doctor_id
                       where a.tenant_id = p.tenant_id and a.patient_id = p.id and d.user_id = :caller
                         and a.deleted_at is null and d.deleted_at is null and d.is_verified
                         and a.status in ('CONFIRMED', 'IN_PROGRESS', 'COMPLETED'))))
            """;

    @Query(value = "select r.* " + SCOPED_STATUS + " order by r.created_at asc, r.id asc",
            countQuery = "select count(*) " + SCOPED_STATUS, nativeQuery = true)
    Page<Prescription> findScopedByStatus(@Param("tenant") Long tenant, @Param("statuses") List<String> statuses,
            @Param("owners") List<Long> owners, @Param("unassigned") boolean unassigned,
            @Param("doctor") boolean doctor, @Param("caller") Long caller, Pageable pageable);

    Optional<Prescription> findByIdAndDeletedAtIsNull(Long id);

    Optional<Prescription> findByPrescriptionNoAndDeletedAtIsNull(String prescriptionNo);

    boolean existsByPrescriptionNoAndDeletedAtIsNull(String prescriptionNo);

    Page<Prescription> findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(
            Long patientId, Pageable pageable);

    List<Prescription> findByPatientIdAndStatusAndDeletedAtIsNull(
            Long patientId, Prescription.Status status);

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
