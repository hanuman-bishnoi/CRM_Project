package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadTag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LeadTagRepository extends JpaRepository<LeadTag, Long> {

    Optional<LeadTag> findByIdAndDeletedAtIsNull(Long id);

    Optional<LeadTag> findByNameIgnoreCaseAndDeletedAtIsNull(String name);

    List<LeadTag> findByDeletedAtIsNullOrderByNameAsc();
}
