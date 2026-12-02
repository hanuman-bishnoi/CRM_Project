package com.agency.crm.prescription.repository;

import com.agency.crm.prescription.entity.PharmacistVerification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface PharmacistVerificationRepository extends JpaRepository<PharmacistVerification, Long> {

    List<PharmacistVerification> findByPrescriptionIdAndDeletedAtIsNullOrderByDecidedAtDesc(
            Long prescriptionId);

    /** Pharmacist dashboard: decisions per pharmacist in a period. */
    @Query("""
           select v.pharmacistId, v.decision, count(v)
           from PharmacistVerification v
           where v.deletedAt is null and v.decidedAt between :from and :to
           group by v.pharmacistId, v.decision
           """)
    List<Object[]> countByPharmacistAndDecision(@Param("from") Instant from, @Param("to") Instant to);

    long countByPharmacistIdAndDecisionAndDecidedAtBetweenAndDeletedAtIsNull(
            Long pharmacistId, PharmacistVerification.Decision decision, Instant from, Instant to);
}
