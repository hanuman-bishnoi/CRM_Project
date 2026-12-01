package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadImportError;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LeadImportErrorRepository extends JpaRepository<LeadImportError, Long> {

    List<LeadImportError> findByBatchIdAndDeletedAtIsNullOrderByRowNumberAsc(Long batchId);

    Page<LeadImportError> findByBatchIdAndDeletedAtIsNull(Long batchId, Pageable pageable);

    long countByBatchIdAndDeletedAtIsNull(Long batchId);
}
