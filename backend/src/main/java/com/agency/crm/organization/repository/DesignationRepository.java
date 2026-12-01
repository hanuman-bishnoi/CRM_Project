package com.agency.crm.organization.repository;

import com.agency.crm.organization.entity.Designation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DesignationRepository extends JpaRepository<Designation, Long> {

    Optional<Designation> findByIdAndDeletedAtIsNull(Long id);

    List<Designation> findByDeletedAtIsNullOrderByLevelOrderAscNameAsc();

    List<Designation> findByDepartmentIdAndDeletedAtIsNullOrderByLevelOrderAsc(Long departmentId);

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);
}
