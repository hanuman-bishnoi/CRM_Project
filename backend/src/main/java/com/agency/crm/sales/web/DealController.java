package com.agency.crm.sales.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.sales.dto.SalesDtos.BoardColumn;
import com.agency.crm.sales.dto.SalesDtos.CloseDealRequest;
import com.agency.crm.sales.dto.SalesDtos.DealRequest;
import com.agency.crm.sales.dto.SalesDtos.DealResponse;
import com.agency.crm.sales.dto.SalesDtos.MoveStageRequest;
import com.agency.crm.sales.dto.SalesDtos.PipelineResponse;
import com.agency.crm.sales.dto.SalesDtos.StageHistoryItem;
import com.agency.crm.sales.dto.SalesDtos.StageRequest;
import com.agency.crm.sales.dto.SalesDtos.StageResponse;
import com.agency.crm.sales.service.DealService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Deals & pipeline", description = "Kanban pipeline and deals")
public class DealController {

    private final DealService dealService;

    // ------------------------------------------------------------- pipeline

    @GetMapping("/pipelines")
    @PreAuthorize("hasAuthority('PIPELINE_VIEW')")
    public List<PipelineResponse> pipelines() {
        return dealService.pipelines();
    }

    @GetMapping("/pipelines/board")
    @PreAuthorize("hasAuthority('PIPELINE_VIEW')")
    @Operation(summary = "Kanban board: one column per open stage with value totals")
    public List<BoardColumn> board(@RequestParam(required = false) Long pipelineId) {
        return dealService.board(pipelineId);
    }

    @PostMapping("/pipelines/{pipelineId}/stages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PIPELINE_EDIT')")
    public StageResponse addStage(@PathVariable Long pipelineId, @Valid @RequestBody StageRequest request) {
        return dealService.addStage(pipelineId, request);
    }

    @PutMapping("/pipelines/stages/{stageId}")
    @PreAuthorize("hasAuthority('PIPELINE_EDIT')")
    public StageResponse updateStage(@PathVariable Long stageId, @Valid @RequestBody StageRequest request) {
        return dealService.updateStage(stageId, request);
    }

    @PostMapping("/pipelines/stages/reorder")
    @PreAuthorize("hasAuthority('PIPELINE_EDIT')")
    public ActionResponse reorder(@RequestBody List<Long> orderedIds) {
        dealService.reorderStages(orderedIds);
        return ActionResponse.ok("Order saved");
    }

    @DeleteMapping("/pipelines/stages/{stageId}")
    @PreAuthorize("hasAuthority('PIPELINE_EDIT')")
    public ActionResponse deleteStage(@PathVariable Long stageId) {
        dealService.deleteStage(stageId);
        return ActionResponse.ok("Stage deleted");
    }

    // ---------------------------------------------------------------- deals

    @GetMapping("/deals")
    @PreAuthorize("hasAuthority('DEAL_VIEW')")
    public PageResponse<DealResponse> list(@RequestParam(required = false) String status,
                                           @RequestParam(required = false) Long ownerId,
                                           @RequestParam(required = false) Long customerId,
                                           @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(dealService.list(status, ownerId, customerId, pageable));
    }

    @GetMapping("/deals/{id}")
    @PreAuthorize("hasAuthority('DEAL_VIEW')")
    public DealResponse get(@PathVariable Long id) {
        return dealService.get(id);
    }

    @PostMapping("/deals")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DEAL_CREATE')")
    public DealResponse create(@Valid @RequestBody DealRequest request) {
        return dealService.create(request);
    }

    @PutMapping("/deals/{id}")
    @PreAuthorize("hasAuthority('DEAL_EDIT')")
    public DealResponse update(@PathVariable Long id, @Valid @RequestBody DealRequest request) {
        return dealService.update(id, request);
    }

    @PatchMapping("/deals/{id}/stage")
    @PreAuthorize("hasAuthority('DEAL_CHANGE_STAGE')")
    @Operation(summary = "Move a deal to another stage (drag and drop)",
            description = "Moving to a Won or Lost stage closes the deal; Lost needs a reason.")
    public DealResponse moveStage(@PathVariable Long id, @Valid @RequestBody MoveStageRequest request) {
        return dealService.moveStage(id, request);
    }

    @PostMapping("/deals/{id}/close")
    @PreAuthorize("hasAuthority('DEAL_CHANGE_STAGE')")
    @Operation(summary = "Mark a deal Won or Lost")
    public DealResponse close(@PathVariable Long id, @Valid @RequestBody CloseDealRequest request) {
        return dealService.close(id, request);
    }

    @GetMapping("/deals/{id}/history")
    @PreAuthorize("hasAuthority('DEAL_VIEW')")
    public List<StageHistoryItem> history(@PathVariable Long id) {
        return dealService.history(id);
    }

    @DeleteMapping("/deals/{id}")
    @PreAuthorize("hasAuthority('DEAL_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        dealService.softDelete(id);
        return ActionResponse.ok("Deal deleted");
    }
}
