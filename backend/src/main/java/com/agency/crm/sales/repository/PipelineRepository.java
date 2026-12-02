package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.Pipeline;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PipelineRepository extends JpaRepository<Pipeline, Long> {

    Optional<Pipeline> findByIdAndDeletedAtIsNull(Long id);

    Optional<Pipeline> findFirstByDefaultPipelineTrueAndDeletedAtIsNull();

    List<Pipeline> findByActiveTrueAndDeletedAtIsNullOrderByNameAsc();
}
