package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.Lead;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface LeadRepository extends JpaRepository<Lead, Long>, JpaSpecificationExecutor<Lead> {

    Optional<Lead> findByIdAndDeletedAtIsNull(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Lead l where l.id in :ids and l.deletedAt is null order by l.id")
    List<Lead> lockActiveLeads(@Param("ids") List<Long> ids);

    /** Duplicate detection on phone or email (blueprint module 3). */
    @Query("""
           select l from Lead l
           where l.deletedAt is null
             and (l.phone = :phone
                  or l.altPhone = :phone
                  or (:email is not null and :email <> '' and lower(l.email) = lower(:email)))
           """)
    List<Lead> findPossibleDuplicates(@Param("phone") String phone, @Param("email") String email);

    boolean existsByPhoneAndDeletedAtIsNull(String phone);

    Page<Lead> findByAssignedToAndDeletedAtIsNull(Long assignedTo, Pageable pageable);

    List<Lead> findByImportBatchIdAndDeletedAtIsNull(Long batchId);

    /** Today's call list: leads assigned to an agent with a due follow-up. */
    @Query("""
           select l from Lead l
           where l.deletedAt is null
             and l.assignedTo = :userId
             and (l.nextFollowUpAt is null or l.nextFollowUpAt <= :until)
             and l.convertedAt is null
           order by l.nextFollowUpAt asc nulls last, l.score desc, l.createdAt asc
           """)
    List<Lead> findCallQueue(@Param("userId") Long userId, @Param("until") Instant until, Pageable pageable);

    /** Stale leads: no activity for N hours (blueprint screen LD-22). */
    @Query("""
           select l from Lead l
           where l.deletedAt is null
             and l.convertedAt is null
             and (l.lastContactedAt is null or l.lastContactedAt < :cutoff)
             and l.createdAt < :cutoff
             and (:assignedTo is null or l.assignedTo = :assignedTo)
           order by l.createdAt asc
           """)
    Page<Lead> findStale(@Param("cutoff") Instant cutoff,
                         @Param("assignedTo") Long assignedTo,
                         Pageable pageable);

    @Query("select count(l) from Lead l where l.deletedAt is null and l.createdAt between :from and :to")
    long countCreatedBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
           select count(l) from Lead l
           where l.deletedAt is null and l.convertedAt between :from and :to
           """)
    long countConvertedBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
           select l.sourceId, count(l) from Lead l
           where l.deletedAt is null and l.createdAt between :from and :to
           group by l.sourceId
           """)
    List<Object[]> countBySourceBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("""
           select l.statusId, count(l) from Lead l
           where l.deletedAt is null
             and (:assignedToIds is null or l.assignedTo in :assignedToIds)
           group by l.statusId
           """)
    List<Object[]> countByStatus(@Param("assignedToIds") List<Long> assignedToIds);

    @Query("""
           select count(l) from Lead l
           where l.deletedAt is null and l.assignedTo = :userId
             and l.nextFollowUpAt is not null and l.nextFollowUpAt < :now
           """)
    long countOverdueFollowUps(@Param("userId") Long userId, @Param("now") Instant now);

    @Modifying
    @Query("update Lead l set l.lastContactedAt = :when where l.id = :id")
    void touchLastContacted(@Param("id") Long id, @Param("when") Instant when);

    @Modifying
    @Query("update Lead l set l.nextFollowUpAt = :when where l.id = :id")
    void setNextFollowUp(@Param("id") Long id, @Param("when") Instant when);
}
