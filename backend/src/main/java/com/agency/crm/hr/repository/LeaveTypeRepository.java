package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.LeaveType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, Long> {

    Optional<LeaveType> findByIdAndDeletedAtIsNull(Long id);

    Optional<LeaveType> findByCodeAndDeletedAtIsNull(String code);

    List<LeaveType> findByDeletedAtIsNullOrderByNameAsc();

    List<LeaveType> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
