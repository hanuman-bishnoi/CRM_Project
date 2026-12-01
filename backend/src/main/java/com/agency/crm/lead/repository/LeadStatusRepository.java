package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LeadStatusRepository extends JpaRepository<LeadStatus, Long> {

    Optional<LeadStatus> findByIdAndDeletedAtIsNull(Long id);

    Optional<LeadStatus> findByCodeAndDeletedAtIsNull(String code);

    Optional<LeadStatus> findFirstByDefaultStatusTrueAndDeletedAtIsNull();

    List<LeadStatus> findByDeletedAtIsNullOrderBySortOrderAsc();

    List<LeadStatus> findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
