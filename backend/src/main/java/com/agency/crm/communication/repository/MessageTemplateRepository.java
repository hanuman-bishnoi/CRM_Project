package com.agency.crm.communication.repository;

import com.agency.crm.communication.entity.MessageTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MessageTemplateRepository extends JpaRepository<MessageTemplate, Long> {

    Optional<MessageTemplate> findByIdAndDeletedAtIsNull(Long id);

    List<MessageTemplate> findByDeletedAtIsNullOrderByCategoryAscNameAsc();

    List<MessageTemplate> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();

    List<MessageTemplate> findByCategoryAndActiveTrueAndDeletedAtIsNull(
            MessageTemplate.Category category);

    boolean existsByNameIgnoreCaseAndDeletedAtIsNull(String name);

    @Modifying
    @Query("update MessageTemplate t set t.usageCount = t.usageCount + 1 where t.id = :id")
    void incrementUsage(@Param("id") Long id);
}
