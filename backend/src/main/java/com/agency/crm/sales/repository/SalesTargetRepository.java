package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.SalesTarget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SalesTargetRepository extends JpaRepository<SalesTarget, Long> {

    Optional<SalesTarget> findByIdAndDeletedAtIsNull(Long id);

    /** Targets whose period covers a date, which the nightly job refreshes. */
    @Query("""
           select t from SalesTarget t
           where t.deletedAt is null and t.periodStart <= :date and t.periodEnd >= :date
           """)
    List<SalesTarget> findActiveOn(@Param("date") LocalDate date);

    @Query("""
           select t from SalesTarget t
           where t.deletedAt is null and t.periodEnd >= :from and t.periodStart <= :to
             and (:userIds is null or t.userId in :userIds or t.userId is null)
           order by t.periodStart desc
           """)
    List<SalesTarget> findOverlapping(@Param("from") LocalDate from, @Param("to") LocalDate to,
                                      @Param("userIds") List<Long> userIds);

    Optional<SalesTarget> findFirstByUserIdAndMetricAndPeriodStartLessThanEqualAndPeriodEndGreaterThanEqualAndDeletedAtIsNull(
            Long userId, SalesTarget.Metric metric, LocalDate start, LocalDate end);
}
