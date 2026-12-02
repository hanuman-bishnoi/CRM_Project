package com.agency.crm.sales.repository;

import com.agency.crm.sales.entity.PipelineStage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PipelineStageRepository extends JpaRepository<PipelineStage, Long> {

    Optional<PipelineStage> findByIdAndDeletedAtIsNull(Long id);

    List<PipelineStage> findByPipelineIdAndDeletedAtIsNullOrderBySortOrderAsc(Long pipelineId);

    Optional<PipelineStage> findFirstByPipelineIdAndStageTypeAndDeletedAtIsNull(
            Long pipelineId, PipelineStage.StageType stageType);
}
