package com.agency.crm.lead.repository;

import com.agency.crm.lead.entity.CustomFieldValue;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CustomFieldValueRepository extends JpaRepository<CustomFieldValue, Long> {

    List<CustomFieldValue> findByEntityTypeAndEntityIdAndDeletedAtIsNull(String entityType, Long entityId);

    Optional<CustomFieldValue> findByFieldIdAndEntityTypeAndEntityIdAndDeletedAtIsNull(
            Long fieldId, String entityType, Long entityId);

    @Modifying
    @Query("delete from CustomFieldValue v where v.entityType = :entityType and v.entityId = :entityId")
    void deleteForEntity(@Param("entityType") String entityType, @Param("entityId") Long entityId);

    boolean existsByFieldIdAndValueTextIgnoreCaseAndDeletedAtIsNull(Long fieldId, String valueText);
}
