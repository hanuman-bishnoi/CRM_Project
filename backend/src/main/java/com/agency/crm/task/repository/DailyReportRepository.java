package com.agency.crm.task.repository;

import com.agency.crm.task.entity.DailyReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DailyReportRepository extends JpaRepository<DailyReport, Long> {

    Optional<DailyReport> findByIdAndDeletedAtIsNull(Long id);

    Optional<DailyReport> findByUserIdAndReportDateAndDeletedAtIsNull(Long userId, LocalDate date);

    Page<DailyReport> findByUserIdAndDeletedAtIsNullOrderByReportDateDesc(Long userId,
                                                                          Pageable pageable);

    @Query("""
           select r from DailyReport r
           where r.deletedAt is null and r.reportDate between :from and :to
             and (:userIds is null or r.userId in :userIds)
             and (:status is null or r.status = :status)
           order by r.reportDate desc, r.userId asc
           """)
    Page<DailyReport> search(@Param("from") LocalDate from,
                             @Param("to") LocalDate to,
                             @Param("userIds") List<Long> userIds,
                             @Param("status") DailyReport.Status status,
                             Pageable pageable);

    /** Who has not submitted a DSR for a date, for the nightly nudge. */
    @Query("select r.userId from DailyReport r where r.deletedAt is null and r.reportDate = :date")
    List<Long> findSubmittedUserIds(@Param("date") LocalDate date);

    long countByReportDateAndDeletedAtIsNull(LocalDate date);
}
