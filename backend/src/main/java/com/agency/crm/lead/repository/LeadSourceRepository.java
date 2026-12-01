package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LeadSourceRepository extends JpaRepository<LeadSource, Long> {

    Optional<LeadSource> findByIdAndDeletedAtIsNull(Long id);

    Optional<LeadSource> findByCodeAndDeletedAtIsNull(String code);

    List<LeadSource> findByDeletedAtIsNullOrderBySortOrderAscNameAsc();

    List<LeadSource> findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
