package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.Payslip;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface PayslipRepository extends JpaRepository<Payslip, Long> {

    Optional<Payslip> findByIdAndDeletedAtIsNull(Long id);

    Optional<Payslip> findByEmployeeIdAndPeriodYearAndPeriodMonthAndDeletedAtIsNull(
            Long employeeId, int year, int month);

    Page<Payslip> findByEmployeeIdAndDeletedAtIsNullOrderByPeriodYearDescPeriodMonthDesc(
            Long employeeId, Pageable pageable);

    List<Payslip> findByPeriodYearAndPeriodMonthAndDeletedAtIsNull(int year, int month);

    Page<Payslip> findByPeriodYearAndPeriodMonthAndDeletedAtIsNull(int year, int month, Pageable pageable);

    @Query("""
           select coalesce(sum(p.netPay), 0) from Payslip p
           where p.deletedAt is null and p.periodYear = :year and p.periodMonth = :month
           """)
    BigDecimal totalNetPay(@Param("year") int year, @Param("month") int month);

    long countByPeriodYearAndPeriodMonthAndStatusAndDeletedAtIsNull(
            int year, int month, Payslip.Status status);
}
