package com.agency.crm.task.repository;

import com.agency.crm.task.entity.Task;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {

    Optional<Task> findByIdAndDeletedAtIsNull(Long id);

    List<Task> findByParentTaskIdAndDeletedAtIsNull(Long parentTaskId);

    List<Task> findByRefTypeAndRefIdAndDeletedAtIsNull(String refType, Long refId);

    @Query("""
           select count(t) from Task t
           where t.deletedAt is null and t.assignedTo = :userId and t.status in :statuses
           """)
    long countOpenForUser(@Param("userId") Long userId,
                          @Param("statuses") List<Task.Status> statuses);

    @Query("""
           select count(t) from Task t
           where t.deletedAt is null and t.assignedTo = :userId
             and t.status in :statuses and t.dueAt < :now
           """)
    long countOverdueForUser(@Param("userId") Long userId,
                             @Param("statuses") List<Task.Status> statuses,
                             @Param("now") Instant now);

    @Query("""
           select count(t) from Task t
           where t.deletedAt is null and t.assignedTo = :userId and t.status = :done
             and t.completedAt between :from and :to
           """)
    long countCompletedByUserBetween(@Param("userId") Long userId,
                                     @Param("done") Task.Status done,
                                     @Param("from") Instant from,
                                     @Param("to") Instant to);

    default long countCompletedByUserBetween(Long userId, Instant from, Instant to) {
        return countCompletedByUserBetween(userId, Task.Status.DONE, from, to);
    }

    /** Reminder job: open tasks whose reminder window has opened. */
    @Query("""
           select t from Task t
           where t.deletedAt is null and t.status in :statuses
             and t.reminderSentAt is null and t.dueAt is not null
             and t.reminderMinutesBefore is not null and t.dueAt <= :horizon
           """)
    List<Task> findDueForReminder(@Param("statuses") List<Task.Status> statuses,
                                  @Param("horizon") Instant horizon);

    /** Recurring task job: templates due to spawn their next instance. */
    @Query("""
           select t from Task t
           where t.deletedAt is null and t.recurring = true
             and t.nextRunOn is not null and t.nextRunOn <= :date
           """)
    List<Task> findRecurringDue(@Param("date") LocalDate date);

    @Query("""
           select t.status, count(t) from Task t
           where t.deletedAt is null and t.createdAt between :from and :to
             and (:userIds is null or t.assignedTo in :userIds)
           group by t.status
           """)
    List<Object[]> countByStatusBetween(@Param("from") Instant from,
                                        @Param("to") Instant to,
                                        @Param("userIds") List<Long> userIds);

    /** Workload view: open tasks per team member. */
    @Query("""
           select t.assignedTo, count(t) from Task t
           where t.deletedAt is null and t.status in :statuses
             and (:userIds is null or t.assignedTo in :userIds)
           group by t.assignedTo
           """)
    List<Object[]> workload(@Param("statuses") List<Task.Status> statuses,
                            @Param("userIds") List<Long> userIds);

    @Modifying
    @Query("update Task t set t.reminderSentAt = :now where t.id in :ids")
    void markRemindersSent(@Param("ids") List<Long> ids, @Param("now") Instant now);

    Page<Task> findByAssignedToAndDeletedAtIsNullOrderByDueAtAsc(Long assignedTo, Pageable pageable);
}
