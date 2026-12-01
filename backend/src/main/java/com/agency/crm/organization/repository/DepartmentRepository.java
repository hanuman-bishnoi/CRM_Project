package com.agency.crm.organization.repository;

import com.agency.crm.organization.entity.Department;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DepartmentRepository extends JpaRepository<Department, Long> {

    Optional<Department> findByIdAndDeletedAtIsNull(Long id);

    List<Department> findByDeletedAtIsNullOrderByNameAsc();

    List<Department> findByBranchIdAndDeletedAtIsNullOrderByNameAsc(Long branchId);

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);
}
