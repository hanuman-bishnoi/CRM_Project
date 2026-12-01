package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.CallLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CallLogRepository extends JpaRepository<CallLog, Long>,
        JpaSpecificationExecutor<CallLog> {

    Optional<CallLog> findByIdAndDeletedAtIsNull(Long id);

    Page<CallLog> findByLeadIdAndDeletedAtIsNullOrderByStartedAtDesc(Long leadId, Pageable pageable);

    Page<CallLog> findByUserIdAndDeletedAtIsNullOrderByStartedAtDesc(Long userId, Pageable pageable);

    List<CallLog> findByPatientIdAndDeletedAtIsNullOrderByStartedAtDesc(Long patientId);

    /**
     * Telecaller performance in one pass: total calls, connected count and talk
     * time per agent. Returns rows of [userId, calls, connected, talkTimeSec].
     */
    @Query("""
           select c.userId,
                  count(c),
                  sum(case when c.status = :connected then 1 else 0 end),
                  coalesce(sum(c.durationSec), 0)
           from CallLog c
           where c.deletedAt is null and c.startedAt between :from and :to
             and (:userIds is null or c.userId in :userIds)
           group by c.userId
           """)
    List<Object[]> aggregatePerformance(@Param("from") Instant from,
                                        @Param("to") Instant to,
                                        @Param("userIds") List<Long> userIds,
                                        @Param("connected") CallLog.Status connected);

    default List<Object[]> aggregatePerformance(Instant from, Instant to, List<Long> userIds) {
        return aggregatePerformance(from, to, userIds, CallLog.Status.CONNECTED);
    }

    @Query("""
           select count(c) from CallLog c
           where c.deletedAt is null and c.userId = :userId and c.startedAt between :from and :to
           """)
    long countByUserBetween(@Param("userId") Long userId,
                            @Param("from") Instant from,
                            @Param("to") Instant to);

    @Query("""
           select count(c) from CallLog c
           where c.deletedAt is null and c.userId = :userId
             and c.status = :status and c.startedAt between :from and :to
           """)
    long countByUserAndStatusBetween(@Param("userId") Long userId,
                                     @Param("status") CallLog.Status status,
                                     @Param("from") Instant from,
                                     @Param("to") Instant to);

    default long countConnectedByUserBetween(Long userId, Instant from, Instant to) {
        return countByUserAndStatusBetween(userId, CallLog.Status.CONNECTED, from, to);
    }

    @Query("""
           select coalesce(sum(c.durationSec), 0) from CallLog c
           where c.deletedAt is null and c.userId = :userId and c.startedAt between :from and :to
           """)
    long sumDurationByUserBetween(@Param("userId") Long userId,
                                  @Param("from") Instant from,
                                  @Param("to") Instant to);

    /** Daily MIS totals: [calls, talkTimeSec, connected]. */
    @Query("""
           select count(c), coalesce(sum(c.durationSec), 0),
                  sum(case when c.status = :connected then 1 else 0 end)
           from CallLog c
           where c.deletedAt is null and c.startedAt between :from and :to
             and (:userIds is null or c.userId in :userIds)
           """)
    List<Object[]> dailyTotals(@Param("from") Instant from,
                               @Param("to") Instant to,
                               @Param("userIds") List<Long> userIds,
                               @Param("connected") CallLog.Status connected);

    default List<Object[]> dailyTotals(Instant from, Instant to, List<Long> userIds) {
        return dailyTotals(from, to, userIds, CallLog.Status.CONNECTED);
    }

    @Query("""
           select c.dispositionId, count(c) from CallLog c
           where c.deletedAt is null and c.startedAt between :from and :to and c.dispositionId is not null
           group by c.dispositionId
           """)
    List<Object[]> countByDisposition(@Param("from") Instant from, @Param("to") Instant to);

    long countByDispositionIdAndDeletedAtIsNull(Long dispositionId);

    long countByScriptIdAndDeletedAtIsNull(Long scriptId);
}
