package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.FollowUp;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface FollowUpRepository extends JpaRepository<FollowUp, Long> {

    Optional<FollowUp> findByIdAndDeletedAtIsNull(Long id);

    List<FollowUp> findByLeadIdAndDeletedAtIsNullOrderByScheduledAtDesc(Long leadId);

    @Query("""
           select f from FollowUp f
           where f.deletedAt is null
             and f.status = :status
             and (:userIds is null or f.assignedTo in :userIds)
             and f.scheduledAt between :from and :to
           order by f.scheduledAt asc
           """)
    Page<FollowUp> findDueBetween(@Param("status") FollowUp.Status status,
                                  @Param("userIds") List<Long> userIds,
                                  @Param("from") Instant from,
                                  @Param("to") Instant to,
                                  Pageable pageable);

    @Query("""
           select f from FollowUp f
           where f.deletedAt is null and f.status = :status
             and (:userIds is null or f.assignedTo in :userIds)
             and f.scheduledAt < :now
           order by f.scheduledAt asc
           """)
    Page<FollowUp> findOverdue(@Param("status") FollowUp.Status status,
                               @Param("userIds") List<Long> userIds,
                               @Param("now") Instant now,
                               Pageable pageable);

    default Page<FollowUp> findOverdue(List<Long> userIds, Instant now, Pageable pageable) {
        return findOverdue(FollowUp.Status.PENDING, userIds, now, pageable);
    }

    default Page<FollowUp> findPendingBetween(List<Long> userIds, Instant from, Instant to, Pageable pageable) {
        return findDueBetween(FollowUp.Status.PENDING, userIds, from, to, pageable);
    }

    /** Reminder job: pending follow-ups whose reminder window has opened. */
    @Query("""
           select f from FollowUp f
           where f.deletedAt is null and f.status = :status
             and f.reminderSentAt is null
             and f.scheduledAt <= :horizon
           """)
    List<FollowUp> findDueForReminder(@Param("status") FollowUp.Status status,
                                      @Param("horizon") Instant horizon);

    default List<FollowUp> findDueForReminder(Instant horizon) {
        return findDueForReminder(FollowUp.Status.PENDING, horizon);
    }

    long countByAssignedToAndStatusAndDeletedAtIsNull(Long userId, FollowUp.Status status);

    @Query("""
           select count(f) from FollowUp f
           where f.deletedAt is null and f.assignedTo = :userId and f.status = :status
             and f.scheduledAt between :from and :to
           """)
    long countByUserStatusBetween(@Param("userId") Long userId,
                                  @Param("status") FollowUp.Status status,
                                  @Param("from") Instant from,
                                  @Param("to") Instant to);

    @Query("""
           select count(f) from FollowUp f
           where f.deletedAt is null and f.status = :status
             and f.scheduledAt between :from and :to
             and (:userIds is null or f.assignedTo in :userIds)
           """)
    long countByStatusBetween(@Param("status") FollowUp.Status status,
                              @Param("from") Instant from,
                              @Param("to") Instant to,
                              @Param("userIds") List<Long> userIds);

    @Modifying
    @Query("update FollowUp f set f.reminderSentAt = :now where f.id in :ids")
    void markRemindersSent(@Param("ids") List<Long> ids, @Param("now") Instant now);

    /** Nightly job: anything still pending after its time becomes MISSED. */
    @Modifying
    @Query("""
           update FollowUp f set f.status = :missed
           where f.status = :pending and f.scheduledAt < :cutoff and f.deletedAt is null
           """)
    int markMissedBefore(@Param("cutoff") Instant cutoff,
                         @Param("pending") FollowUp.Status pending,
                         @Param("missed") FollowUp.Status missed);

    default int markMissedBefore(Instant cutoff) {
        return markMissedBefore(cutoff, FollowUp.Status.PENDING, FollowUp.Status.MISSED);
    }
}
