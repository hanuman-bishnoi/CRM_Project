package com.agency.crm.sales.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.sales.dto.SalesDtos.BoardColumn;
import com.agency.crm.sales.dto.SalesDtos.CloseDealRequest;
import com.agency.crm.sales.dto.SalesDtos.DealRequest;
import com.agency.crm.sales.dto.SalesDtos.DealResponse;
import com.agency.crm.sales.dto.SalesDtos.MoveStageRequest;
import com.agency.crm.sales.dto.SalesDtos.PipelineResponse;
import com.agency.crm.sales.dto.SalesDtos.StageHistoryItem;
import com.agency.crm.sales.dto.SalesDtos.StageRequest;
import com.agency.crm.sales.dto.SalesDtos.StageResponse;
import com.agency.crm.sales.entity.Customer;
import com.agency.crm.sales.entity.Deal;
import com.agency.crm.sales.entity.DealStageHistory;
import com.agency.crm.sales.entity.Pipeline;
import com.agency.crm.sales.entity.PipelineStage;
import com.agency.crm.sales.repository.CustomerRepository;
import com.agency.crm.sales.repository.DealRepository;
import com.agency.crm.sales.repository.DealStageHistoryRepository;
import com.agency.crm.sales.repository.PipelineRepository;
import com.agency.crm.sales.repository.PipelineStageRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pipeline, Kanban board and deals (blueprint module 5).
 *
 * <p>Moving a deal to a Won or Lost stage closes it, so the stage and the deal
 * status can never disagree. Every move is written to the stage history.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DealService {

    private final DealRepository dealRepository;
    private final DealStageHistoryRepository historyRepository;
    private final PipelineRepository pipelineRepository;
    private final PipelineStageRepository stageRepository;
    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;

    // ------------------------------------------------------------- pipeline

    public Pipeline defaultPipeline() {
        return pipelineRepository.findFirstByDefaultPipelineTrueAndDeletedAtIsNull()
                .or(() -> pipelineRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                        .stream().findFirst())
                .orElseThrow(() -> new BusinessRuleException("NO_PIPELINE",
                        "No sales pipeline is configured"));
    }

    public List<PipelineResponse> pipelines() {
        return pipelineRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc().stream()
                .map(pipeline -> new PipelineResponse(pipeline.getId(), pipeline.getName(),
                        pipeline.isDefaultPipeline(), pipeline.isActive(), stages(pipeline.getId())))
                .toList();
    }

    public List<StageResponse> stages(Long pipelineId) {
        List<Long> owners = dataScopeResolver.visibleUserIds().orElse(null);
        Map<Long, long[]> counts = new HashMap<>();
        Map<Long, BigDecimal> values = new HashMap<>();
        dealRepository.stageTotals(pipelineId, owners, Deal.Status.OPEN).forEach(row -> {
            counts.put((Long) row[0], new long[]{((Number) row[1]).longValue()});
            values.put((Long) row[0], (BigDecimal) row[2]);
        });

        return stageRepository.findByPipelineIdAndDeletedAtIsNullOrderBySortOrderAsc(pipelineId).stream()
                .map(stage -> toStageResponse(stage,
                        counts.getOrDefault(stage.getId(), new long[]{0})[0],
                        values.getOrDefault(stage.getId(), BigDecimal.ZERO)))
                .toList();
    }

    @Transactional
    public StageResponse addStage(Long pipelineId, StageRequest request) {
        pipelineRepository.findByIdAndDeletedAtIsNull(pipelineId)
                .orElseThrow(() -> new NotFoundException("Pipeline", pipelineId));
        PipelineStage stage = new PipelineStage();
        stage.setPipelineId(pipelineId);
        applyStage(stage, request);
        return toStageResponse(stageRepository.save(stage), 0, BigDecimal.ZERO);
    }

    @Transactional
    public StageResponse updateStage(Long stageId, StageRequest request) {
        PipelineStage stage = requireStage(stageId);
        applyStage(stage, request);
        return toStageResponse(stageRepository.save(stage), 0, BigDecimal.ZERO);
    }

    @Transactional
    public void reorderStages(List<Long> orderedIds) {
        int order = 10;
        for (Long id : orderedIds) {
            PipelineStage stage = requireStage(id);
            stage.setSortOrder(order);
            stageRepository.save(stage);
            order += 10;
        }
    }

    @Transactional
    public void deleteStage(Long stageId) {
        PipelineStage stage = requireStage(stageId);
        long deals = dealRepository.stageTotals(stage.getPipelineId(), null, Deal.Status.OPEN).stream()
                .filter(row -> row[0].equals(stageId))
                .mapToLong(row -> ((Number) row[1]).longValue()).sum();
        if (deals > 0) {
            throw new BusinessRuleException("STAGE_IN_USE",
                    deals + " open deal(s) are in this stage. Move them first.");
        }
        stage.softDelete();
        stageRepository.save(stage);
    }

    private void applyStage(PipelineStage stage, StageRequest request) {
        stage.setName(request.name().trim());
        stage.setSortOrder(request.sortOrder() <= 0 ? 100 : request.sortOrder());
        stage.setProbability(Math.min(100, Math.max(0, request.probability())));
        stage.setStageType(PipelineStage.StageType.valueOf(request.stageType().trim().toUpperCase()));
    }

    // ---------------------------------------------------------------- board

    /** Kanban board: one column per stage with its open deals. */
    public List<BoardColumn> board(Long pipelineId) {
        Long targetPipeline = pipelineId != null ? pipelineId : defaultPipeline().getId();
        List<Long> owners = dataScopeResolver.visibleUserIds().orElse(null);

        Map<Long, List<Deal>> byStage = new HashMap<>();
        dealRepository.findOpenBoard(targetPipeline, owners)
                .forEach(deal -> byStage.computeIfAbsent(deal.getStageId(), key -> new java.util.ArrayList<>())
                        .add(deal));

        return stages(targetPipeline).stream()
                .filter(stage -> !"WON".equals(stage.stageType()) && !"LOST".equals(stage.stageType()))
                .map(stage -> new BoardColumn(stage, byStage.getOrDefault(stage.id(), List.of()).stream()
                        .map(this::toResponse).toList()))
                .toList();
    }

    // ---------------------------------------------------------------- deals

    public DealResponse get(Long id) {
        Deal deal = requireDeal(id);
        dataScopeResolver.assertCanAccessOwner(deal.getOwnerId());
        return toResponse(deal);
    }

    public Page<DealResponse> list(String status, Long ownerId, Long customerId, Pageable pageable) {
        List<Long> owners;
        if (ownerId != null) {
            dataScopeResolver.assertCanAccessOwner(ownerId);
            owners = List.of(ownerId);
        } else {
            owners = dataScopeResolver.visibleUserIds().orElse(null);
        }
        Deal.Status dealStatus = status == null || status.isBlank() ? null
                : Deal.Status.valueOf(status.trim().toUpperCase());

        return dealRepository.findAll((root, query, builder) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new java.util.ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (owners != null) {
                predicates.add(owners.isEmpty() ? builder.disjunction() : root.get("ownerId").in(owners));
            }
            if (dealStatus != null) {
                predicates.add(builder.equal(root.get("status"), dealStatus));
            }
            if (customerId != null) {
                predicates.add(builder.equal(root.get("customerId"), customerId));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        }, pageable).map(this::toResponse);
    }

    @Transactional
    public DealResponse create(DealRequest request) {
        Pipeline pipeline = request.pipelineId() != null
                ? pipelineRepository.findByIdAndDeletedAtIsNull(request.pipelineId())
                        .orElseThrow(() -> new NotFoundException("Pipeline", request.pipelineId()))
                : defaultPipeline();

        PipelineStage stage = request.stageId() != null ? requireStage(request.stageId())
                : stageRepository.findByPipelineIdAndDeletedAtIsNullOrderBySortOrderAsc(pipeline.getId())
                        .stream().filter(candidate -> !candidate.isClosed()).findFirst()
                        .orElseThrow(() -> new BusinessRuleException("NO_STAGE",
                                "The pipeline has no open stage"));
        if (stage.isClosed()) {
            throw new BusinessRuleException("STAGE_CLOSED",
                    "A new deal cannot start in a Won or Lost stage");
        }
        if (request.customerId() != null) {
            customerRepository.findByIdAndDeletedAtIsNull(request.customerId())
                    .orElseThrow(() -> new NotFoundException("Customer", request.customerId()));
        }

        Deal deal = new Deal();
        deal.setTitle(request.title().trim());
        deal.setCustomerId(request.customerId());
        deal.setLeadId(request.leadId());
        deal.setPipelineId(pipeline.getId());
        deal.setStageId(stage.getId());
        deal.setOwnerId(request.ownerId() != null ? request.ownerId() : SecurityUtils.requireUserId());
        deal.setBranchId(request.branchId());
        deal.setValue(request.value());
        deal.setProbability(request.probability() != null ? request.probability() : stage.getProbability());
        deal.setExpectedCloseOn(request.expectedCloseOn());
        deal.setNotes(request.notes());
        Deal saved = dealRepository.save(deal);

        recordMove(saved, null, stage.getId(), "Deal created");
        auditService.record("Deal", saved.getId(), AuditLog.Action.CREATE, "Created deal " + saved.getTitle());
        return toResponse(saved);
    }

    @Transactional
    public DealResponse update(Long id, DealRequest request) {
        Deal deal = requireDeal(id);
        dataScopeResolver.assertCanAccessOwner(deal.getOwnerId());
        if (!deal.isOpen()) {
            throw new BusinessRuleException("DEAL_CLOSED", "A closed deal cannot be edited");
        }
        deal.setTitle(request.title().trim());
        deal.setCustomerId(request.customerId());
        deal.setValue(request.value());
        if (request.probability() != null) {
            deal.setProbability(request.probability());
        }
        deal.setExpectedCloseOn(request.expectedCloseOn());
        deal.setNotes(request.notes());
        if (request.ownerId() != null) {
            deal.setOwnerId(request.ownerId());
        }
        return toResponse(dealRepository.save(deal));
    }

    /** Drag-and-drop on the Kanban board. */
    @Transactional
    public DealResponse moveStage(Long id, MoveStageRequest request) {
        Deal deal = requireDeal(id);
        dataScopeResolver.assertCanAccessOwner(deal.getOwnerId());
        if (!deal.isOpen()) {
            throw new BusinessRuleException("DEAL_CLOSED", "A closed deal cannot be moved");
        }

        PipelineStage target = requireStage(request.stageId());
        if (!target.getPipelineId().equals(deal.getPipelineId())) {
            throw new BusinessRuleException("WRONG_PIPELINE", "That stage belongs to another pipeline");
        }
        if (target.getId().equals(deal.getStageId())) {
            return toResponse(deal);
        }

        Long previousStage = deal.getStageId();
        deal.setStageId(target.getId());
        deal.setProbability(target.getProbability());

        if (target.getStageType() == PipelineStage.StageType.WON) {
            closeAs(deal, Deal.Status.WON, null);
        } else if (target.getStageType() == PipelineStage.StageType.LOST) {
            if (request.note() == null || request.note().isBlank()) {
                throw new BusinessRuleException("REASON_REQUIRED", "Give a reason for losing the deal");
            }
            closeAs(deal, Deal.Status.LOST, request.note());
        }

        Deal saved = dealRepository.save(deal);
        recordMove(saved, previousStage, target.getId(), request.note());
        return toResponse(saved);
    }

    /** Mark Won or Lost from the deal screen (blueprint screen SL-10). */
    @Transactional
    public DealResponse close(Long id, CloseDealRequest request) {
        Deal deal = requireDeal(id);
        dataScopeResolver.assertCanAccessOwner(deal.getOwnerId());
        if (!deal.isOpen()) {
            throw new BusinessRuleException("DEAL_CLOSED", "This deal is already closed");
        }

        PipelineStage.StageType type;
        Deal.Status status;
        switch (request.outcome().trim().toUpperCase()) {
            case "WON" -> {
                type = PipelineStage.StageType.WON;
                status = Deal.Status.WON;
            }
            case "LOST" -> {
                type = PipelineStage.StageType.LOST;
                status = Deal.Status.LOST;
                if (request.reason() == null || request.reason().isBlank()) {
                    throw new BusinessRuleException("REASON_REQUIRED", "Give a reason for losing the deal");
                }
            }
            default -> throw new BusinessRuleException("INVALID_OUTCOME", "Outcome must be WON or LOST");
        }

        Long previousStage = deal.getStageId();
        PipelineStage closing = stageRepository
                .findFirstByPipelineIdAndStageTypeAndDeletedAtIsNull(deal.getPipelineId(), type)
                .orElseThrow(() -> new BusinessRuleException("NO_CLOSING_STAGE",
                        "The pipeline has no " + type + " stage"));
        deal.setStageId(closing.getId());
        deal.setProbability(closing.getProbability());
        closeAs(deal, status, request.reason());

        Deal saved = dealRepository.save(deal);
        recordMove(saved, previousStage, closing.getId(), request.reason());
        auditService.record("Deal", id, AuditLog.Action.STATUS_CHANGE,
                "Deal " + status + (request.reason() == null ? "" : ": " + request.reason()));
        return toResponse(saved);
    }

    @Transactional
    public void softDelete(Long id) {
        Deal deal = requireDeal(id);
        dataScopeResolver.assertCanAccessOwner(deal.getOwnerId());
        deal.softDelete();
        dealRepository.save(deal);
        auditService.record("Deal", id, AuditLog.Action.DELETE, "Deleted deal " + deal.getTitle());
    }

    public List<StageHistoryItem> history(Long dealId) {
        Deal deal = requireDeal(dealId);
        dataScopeResolver.assertCanAccessOwner(deal.getOwnerId());
        return historyRepository.findByDealIdAndDeletedAtIsNullOrderByChangedAtDesc(dealId).stream()
                .map(entry -> new StageHistoryItem(entry.getId(), entry.getFromStageId(),
                        stageName(entry.getFromStageId()), entry.getToStageId(),
                        stageName(entry.getToStageId()), entry.getChangedBy(),
                        userName(entry.getChangedBy()), entry.getChangedAt(),
                        entry.getDaysInStage(), entry.getNote()))
                .toList();
    }

    // -------------------------------------------------------------- helpers

    private void closeAs(Deal deal, Deal.Status status, String reason) {
        deal.setStatus(status);
        deal.setClosedAt(Instant.now());
        deal.setLostReason(status == Deal.Status.LOST ? reason : null);
    }

    private void recordMove(Deal deal, Long fromStageId, Long toStageId, String note) {
        Integer daysInStage = null;
        if (fromStageId != null) {
            daysInStage = historyRepository
                    .findFirstByDealIdAndDeletedAtIsNullOrderByChangedAtDesc(deal.getId())
                    .map(last -> (int) Duration.between(last.getChangedAt(), Instant.now()).toDays())
                    .orElse(null);
        }
        DealStageHistory history = new DealStageHistory();
        history.setDealId(deal.getId());
        history.setFromStageId(fromStageId);
        history.setToStageId(toStageId);
        history.setChangedBy(SecurityUtils.currentUserId());
        history.setDaysInStage(daysInStage);
        history.setNote(note);
        historyRepository.save(history);
    }

    public Deal requireDeal(Long id) {
        return dealRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Deal", id));
    }

    private PipelineStage requireStage(Long id) {
        return stageRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Pipeline stage", id));
    }

    private StageResponse toStageResponse(PipelineStage stage, long dealCount, BigDecimal totalValue) {
        return new StageResponse(stage.getId(), stage.getPipelineId(), stage.getName(),
                stage.getSortOrder(), stage.getProbability(), stage.getStageType().name(),
                dealCount, totalValue);
    }

    public DealResponse toResponse(Deal deal) {
        String customerName = deal.getCustomerId() == null ? null
                : customerRepository.findByIdAndDeletedAtIsNull(deal.getCustomerId())
                        .map(Customer::getName).orElse(null);
        return new DealResponse(deal.getId(), deal.getTitle(), deal.getCustomerId(), customerName,
                deal.getLeadId(), deal.getPipelineId(), deal.getStageId(), stageName(deal.getStageId()),
                deal.getOwnerId(), userName(deal.getOwnerId()), deal.getValue(), deal.getProbability(),
                deal.weightedValue(), deal.getExpectedCloseOn(), deal.getStatus().name(),
                deal.getLostReason(), deal.getNotes(), deal.getClosedAt(), deal.getCreatedAt());
    }

    private String stageName(Long stageId) {
        return stageId == null ? null
                : stageRepository.findByIdAndDeletedAtIsNull(stageId).map(PipelineStage::getName).orElse(null);
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }
}
