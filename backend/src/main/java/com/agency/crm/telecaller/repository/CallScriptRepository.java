package com.agency.crm.telecaller.repository;

import com.agency.crm.telecaller.entity.CallScript;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CallScriptRepository extends JpaRepository<CallScript, Long> {

    Optional<CallScript> findByIdAndDeletedAtIsNull(Long id);

    List<CallScript> findByDeletedAtIsNullOrderByTitleAsc();

    List<CallScript> findByActiveTrueAndDeletedAtIsNullOrderByTitleAsc();

    List<CallScript> findByCategoryAndActiveTrueAndDeletedAtIsNull(String category);
}
