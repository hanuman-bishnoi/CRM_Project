package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.LeadAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface LeadAssignmentRepository extends JpaRepository<LeadAssignment, Long> {

    List<LeadAssignment> findByLeadIdAndDeletedAtIsNullOrderByAssignedAtDesc(Long leadId);

    @Query("""
           select a.toUserId, count(a) from LeadAssignment a
           where a.deletedAt is null and a.assignedAt between :from and :to
           group by a.toUserId
           """)
    List<Object[]> countAssignmentsPerUser(@Param("from") Instant from, @Param("to") Instant to);
}
