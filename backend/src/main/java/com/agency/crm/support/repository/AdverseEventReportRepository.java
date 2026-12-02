package com.agency.crm.support.repository;

import com.agency.crm.support.entity.AdverseEventReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.Optional;

public interface AdverseEventReportRepository extends JpaRepository<AdverseEventReport, Long>,
        JpaSpecificationExecutor<AdverseEventReport> {
    Optional<AdverseEventReport> findByIdAndDeletedAtIsNull(Long id);
}
