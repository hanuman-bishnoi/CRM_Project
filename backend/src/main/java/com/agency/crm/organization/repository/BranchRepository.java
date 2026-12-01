package com.agency.crm.organization.repository;

import com.agency.crm.organization.entity.Branch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BranchRepository extends JpaRepository<Branch, Long> {

    Optional<Branch> findByIdAndDeletedAtIsNull(Long id);

    Optional<Branch> findByCodeAndDeletedAtIsNull(String code);

    List<Branch> findByDeletedAtIsNullOrderByNameAsc();

    List<Branch> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
