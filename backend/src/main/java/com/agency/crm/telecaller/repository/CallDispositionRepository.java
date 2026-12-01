package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.CallDisposition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallDispositionRepository extends JpaRepository<CallDisposition, Long> {

    Optional<CallDisposition> findByIdAndDeletedAtIsNull(Long id);

    Optional<CallDisposition> findByCodeAndDeletedAtIsNull(String code);

    List<CallDisposition> findByDeletedAtIsNullOrderBySortOrderAsc();

    List<CallDisposition> findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc();

    boolean existsByCodeAndDeletedAtIsNull(String code);
}
