package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LeadNoteRepository extends JpaRepository<LeadNote, Long> {

    List<LeadNote> findByLeadIdAndDeletedAtIsNullOrderByPinnedDescCreatedAtDesc(Long leadId);

    long countByLeadIdAndDeletedAtIsNull(Long leadId);
}
