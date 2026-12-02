package com.agency.crm.support.repository;

import com.agency.crm.support.entity.ControlledDrugEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import java.util.Optional;

public interface ControlledDrugEntryRepository extends JpaRepository<ControlledDrugEntry, Long>,
        JpaSpecificationExecutor<ControlledDrugEntry> {
    Optional<ControlledDrugEntry> findByIdAndDeletedAtIsNull(Long id);
}
