package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadTagMap;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LeadTagMapRepository extends JpaRepository<LeadTagMap, Long> {

    List<LeadTagMap> findByLeadIdAndDeletedAtIsNull(Long leadId);

    @Query("select m.tagId from LeadTagMap m where m.leadId = :leadId and m.deletedAt is null")
    List<Long> findTagIdsByLead(@Param("leadId") Long leadId);

    @Query("select m.leadId from LeadTagMap m where m.tagId in :tagIds and m.deletedAt is null")
    List<Long> findLeadIdsByTags(@Param("tagIds") List<Long> tagIds);

    @Modifying
    @Query("delete from LeadTagMap m where m.leadId = :leadId")
    void deleteByLeadId(@Param("leadId") Long leadId);

    long countByTagIdAndDeletedAtIsNull(Long tagId);
}
