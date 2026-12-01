package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.SalaryStructure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SalaryStructureRepository extends JpaRepository<SalaryStructure, Long> {

    Optional<SalaryStructure> findByIdAndDeletedAtIsNull(Long id);

    List<SalaryStructure> findByEmployeeIdAndDeletedAtIsNullOrderByEffectiveFromDesc(Long employeeId);

    /** The structure in force on a date, which payroll must use. */
    @Query("""
           select s from SalaryStructure s
           where s.deletedAt is null and s.employeeId = :employeeId
             and s.effectiveFrom <= :date
             and (s.effectiveTo is null or s.effectiveTo >= :date)
           order by s.effectiveFrom desc
           """)
    List<SalaryStructure> findEffectiveOn(@Param("employeeId") Long employeeId,
                                          @Param("date") LocalDate date);

    default Optional<SalaryStructure> findCurrent(Long employeeId, LocalDate date) {
        return findEffectiveOn(employeeId, date).stream().findFirst();
    }
}
