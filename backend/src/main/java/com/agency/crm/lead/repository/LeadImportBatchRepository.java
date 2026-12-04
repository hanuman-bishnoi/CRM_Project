package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadImportBatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface LeadImportBatchRepository extends JpaRepository<LeadImportBatch, Long> {

    Optional<LeadImportBatch> findByIdAndDeletedAtIsNull(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from LeadImportBatch b where b.id = :id and b.deletedAt is null")
    Optional<LeadImportBatch> lockBatch(@Param("id") Long id);

    Page<LeadImportBatch> findByDeletedAtIsNullOrderByCreatedAtDesc(Pageable pageable);

    Page<LeadImportBatch> findByCreatedByInAndDeletedAtIsNullOrderByCreatedAtDesc(
            java.util.Collection<Long> users, Pageable pageable);
}
