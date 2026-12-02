package com.agency.crm.reports.repository;

import com.agency.crm.reports.entity.SavedReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface SavedReportRepository extends JpaRepository<SavedReport, Long>,
        JpaSpecificationExecutor<SavedReport> {
    Optional<SavedReport> findByIdAndDeletedAtIsNull(Long id);
    Optional<SavedReport> findByOwnerIdAndNameIgnoreCaseAndDeletedAtIsNull(Long ownerId, String name);
    List<SavedReport> findByOwnerIdAndReportTypeAndDefaultReportTrueAndDeletedAtIsNull(Long ownerId, String reportType);
}
