package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadActivity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LeadActivityRepository extends JpaRepository<LeadActivity, Long> {

    Page<LeadActivity> findByLeadIdAndDeletedAtIsNullOrderByOccurredAtDesc(Long leadId, Pageable pageable);

    List<LeadActivity> findTop50ByLeadIdAndDeletedAtIsNullOrderByOccurredAtDesc(Long leadId);

    long countByLeadIdAndDeletedAtIsNull(Long leadId);
}
