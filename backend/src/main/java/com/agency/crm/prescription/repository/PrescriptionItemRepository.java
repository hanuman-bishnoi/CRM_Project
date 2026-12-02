package com.agency.crm.prescription.repository;

import com.agency.crm.prescription.entity.PrescriptionItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PrescriptionItemRepository extends JpaRepository<PrescriptionItem, Long> {

    Optional<PrescriptionItem> findByIdAndDeletedAtIsNull(Long id);

    List<PrescriptionItem> findByPrescriptionIdAndDeletedAtIsNullOrderBySortOrderAsc(Long prescriptionId);

    @Query("""
           select i.medicineId from PrescriptionItem i
           where i.prescriptionId = :prescriptionId and i.deletedAt is null and i.medicineId is not null
           """)
    List<Long> findMedicineIds(@Param("prescriptionId") Long prescriptionId);

    @Modifying
    @Query("delete from PrescriptionItem i where i.prescriptionId = :prescriptionId")
    void deleteByPrescriptionId(@Param("prescriptionId") Long prescriptionId);

    long countByPrescriptionIdAndDeletedAtIsNull(Long prescriptionId);
}
