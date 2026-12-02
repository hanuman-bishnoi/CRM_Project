package com.agency.crm.prescription.repository;

import com.agency.crm.prescription.entity.PrescriptionStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PrescriptionStatusHistoryRepository
        extends JpaRepository<PrescriptionStatusHistory, Long> {

    List<PrescriptionStatusHistory> findByPrescriptionIdAndDeletedAtIsNullOrderByChangedAtDesc(
            Long prescriptionId);
}
