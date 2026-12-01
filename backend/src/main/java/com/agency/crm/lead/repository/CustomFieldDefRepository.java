package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.CustomFieldDef;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomFieldDefRepository extends JpaRepository<CustomFieldDef, Long> {

    Optional<CustomFieldDef> findByIdAndDeletedAtIsNull(Long id);

    List<CustomFieldDef> findByEntityTypeAndDeletedAtIsNullOrderBySortOrderAsc(
            CustomFieldDef.EntityType entityType);

    List<CustomFieldDef> findByEntityTypeAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc(
            CustomFieldDef.EntityType entityType);

    Optional<CustomFieldDef> findByEntityTypeAndFieldKeyAndDeletedAtIsNull(
            CustomFieldDef.EntityType entityType, String fieldKey);
}
