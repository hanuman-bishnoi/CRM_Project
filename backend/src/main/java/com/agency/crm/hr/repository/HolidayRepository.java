package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    Optional<Holiday> findByIdAndDeletedAtIsNull(Long id);

    List<Holiday> findByHolidayDateBetweenAndDeletedAtIsNullOrderByHolidayDateAsc(
            LocalDate from, LocalDate to);

    /** Holidays that apply to a branch: branch-specific plus company-wide. */
    @Query("""
           select h from Holiday h
           where h.deletedAt is null and h.holidayDate = :date
             and (h.branchId is null or h.branchId = :branchId)
           """)
    List<Holiday> findForDate(@Param("date") LocalDate date, @Param("branchId") Long branchId);

    @Query("""
           select h from Holiday h
           where h.deletedAt is null and h.holidayDate between :from and :to
             and (h.branchId is null or h.branchId = :branchId)
           order by h.holidayDate
           """)
    List<Holiday> findForRange(@Param("from") LocalDate from,
                               @Param("to") LocalDate to,
                               @Param("branchId") Long branchId);

    boolean existsByHolidayDateAndBranchIdAndDeletedAtIsNull(LocalDate date, Long branchId);
}
