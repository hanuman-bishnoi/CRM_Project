package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.Employee;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long>,
        JpaSpecificationExecutor<Employee> {

    Optional<Employee> findByIdAndDeletedAtIsNull(Long id);

    Optional<Employee> findByUserIdAndDeletedAtIsNull(Long userId);

    Optional<Employee> findByEmployeeCodeAndDeletedAtIsNull(String employeeCode);

    boolean existsByEmployeeCodeAndDeletedAtIsNull(String employeeCode);

    Page<Employee> findByDeletedAtIsNull(Pageable pageable);

    List<Employee> findByStatusAndDeletedAtIsNull(Employee.Status status);

    List<Employee> findByBranchIdAndStatusAndDeletedAtIsNull(Long branchId, Employee.Status status);

    long countByStatusAndDeletedAtIsNull(Employee.Status status);

    /** Birthdays today, used by the celebration job. Year is never exposed. */
    @Query(value = """
           select * from employees e
           where e.tenant_id = :tenantId and e.deleted_at is null and e.status = 'ACTIVE' and e.date_of_birth is not null
             and extract(month from e.date_of_birth) = :month
             and extract(day from e.date_of_birth) = :day
           """, nativeQuery = true)
    List<Employee> findBirthdaysOn(@Param("tenantId") long tenantId,
                                   @Param("month") int month, @Param("day") int day);

    @Query(value = """
           select * from employees e
           where e.tenant_id = :tenantId and e.deleted_at is null and e.status = 'ACTIVE'
             and extract(month from e.joined_on) = :month
             and extract(day from e.joined_on) = :day
             and e.joined_on < :today
           """, nativeQuery = true)
    List<Employee> findWorkAnniversariesOn(@Param("tenantId") long tenantId, @Param("month") int month,
                                           @Param("day") int day,
                                           @Param("today") java.time.LocalDate today);

    @Query(value = """
           select * from employees e
           where e.tenant_id = :tenantId and e.deleted_at is null and e.status = 'ACTIVE' and e.date_of_birth is not null
             and extract(month from e.date_of_birth) = :month
           order by extract(day from e.date_of_birth)
           """, nativeQuery = true)
    List<Employee> findBirthdaysInMonth(@Param("tenantId") long tenantId, @Param("month") int month);

    @Query(value = """
           select * from employees e
           where e.tenant_id = :tenantId and e.deleted_at is null and e.status = 'ACTIVE'
             and e.joined_on < :yearStart and extract(month from e.joined_on) = :month
           """, nativeQuery = true)
    List<Employee> findWorkAnniversariesInMonth(@Param("tenantId") long tenantId, @Param("month") int month,
                                               @Param("yearStart") java.time.LocalDate yearStart);

    @Query("select e.id from Employee e where e.deletedAt is null and e.status = :status")
    List<Long> findIdsByStatus(@Param("status") Employee.Status status);
}
