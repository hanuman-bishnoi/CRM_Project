package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.Shift;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShiftRepository extends JpaRepository<Shift, Long> {

    Optional<Shift> findByIdAndDeletedAtIsNull(Long id);

    List<Shift> findByDeletedAtIsNullOrderByStartTimeAsc();

    List<Shift> findByActiveTrueAndDeletedAtIsNullOrderByStartTimeAsc();

    Optional<Shift> findFirstByActiveTrueAndDeletedAtIsNullOrderByStartTimeAsc();

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);
}
