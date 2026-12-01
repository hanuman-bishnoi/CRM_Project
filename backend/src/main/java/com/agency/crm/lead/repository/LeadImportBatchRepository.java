package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadImportBatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface LeadImportBatchRepository extends JpaRepository<LeadImportBatch, Long> {

    Optional<LeadImportBatch> findByIdAndDeletedAtIsNull(Long id);

    Page<LeadImportBatch> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);
}
