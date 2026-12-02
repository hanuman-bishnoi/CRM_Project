package com.agency.crm.inventory.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.inventory.dto.InventoryDtos.AdjustmentRequest;
import com.agency.crm.inventory.dto.InventoryDtos.AllocationLine;
import com.agency.crm.inventory.dto.InventoryDtos.BatchResponse;
import com.agency.crm.inventory.dto.InventoryDtos.MovementResponse;
import com.agency.crm.inventory.dto.InventoryDtos.StockOverview;
import com.agency.crm.inventory.dto.InventoryDtos.StockSummaryItem;
import com.agency.crm.inventory.entity.InventoryStock;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.entity.MedicineBatch;
import com.agency.crm.inventory.entity.StockMovement;
import com.agency.crm.inventory.entity.StockSummaryView;
import com.agency.crm.inventory.entity.Warehouse;
import com.agency.crm.inventory.repository.InventoryStockRepository;
import com.agency.crm.inventory.repository.MedicineBatchRepository;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.inventory.repository.StockMovementRepository;
import com.agency.crm.inventory.repository.StockSummaryRepository;
import com.agency.crm.inventory.repository.WarehouseRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Stock movement engine (blueprint module 13 and the 5.13 domain rules).
 *
 * <p>Guarantees:
 * <ul>
 *   <li><b>FEFO</b> - the batch expiring first is allocated first</li>
 *   <li><b>No overselling</b> - allocation locks the candidate batch rows with
 *       {@code SELECT ... FOR UPDATE}, so two orders for the last unit cannot
 *       both succeed</li>
 *   <li><b>No expired or recalled stock</b> - such batches are never allocated,
 *       enforced here and by a DB CHECK</li>
 *   <li><b>Audit trail</b> - every change writes a {@code stock_movements} row
 *       with the quantity before and after</li>
 *   <li><b>Summary consistency</b> - the per-medicine roll-up is recomputed from
 *       the batches after every change, so total always equals the batch sum</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class StockService {

    private final MedicineRepository medicineRepository;
    private final MedicineBatchRepository batchRepository;
    private final InventoryStockRepository inventoryStockRepository;
    private final StockMovementRepository movementRepository;
    private final StockSummaryRepository stockSummaryRepository;
    private final WarehouseRepository warehouseRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final AuditService auditService;

    // ---------------------------------------------------- FEFO allocation

    /**
     * Allocates {@code quantity} units of a medicine across batches, earliest
     * expiry first, and reserves them.
     *
     * @throws BusinessRuleException when there is not enough sellable stock
     */
    @Transactional
    public List<AllocationLine> allocateFefo(Long medicineId, Long warehouseId, int quantity,
                                             String refType, Long refId) {
        if (quantity <= 0) {
            throw new BusinessRuleException("INVALID_QUANTITY", "Quantity must be at least 1");
        }
        Medicine medicine = requireMedicine(medicineId);

        List<MedicineBatch> candidates = batchRepository.findFefoForUpdate(medicineId, warehouseId);
        int available = candidates.stream().mapToInt(MedicineBatch::sellableQuantity).sum();

        if (available < quantity) {
            throw new BusinessRuleException("INSUFFICIENT_STOCK",
                    "%s: only %d unit(s) available, %d requested"
                            .formatted(medicine.getBrandName(), available, quantity));
        }

        List<AllocationLine> allocations = new ArrayList<>();
        int remaining = quantity;

        for (MedicineBatch batch : candidates) {
            if (remaining <= 0) {
                break;
            }
            if (!batch.isAllocatable()) {
                // Defensive: the query already filters these out.
                continue;
            }
            int take = Math.min(batch.sellableQuantity(), remaining);

            int before = batch.getQtyReserved();
            batch.setQtyReserved(before + take);
            batchRepository.save(batch);

            recordMovement(batch, StockMovement.MovementType.RESERVE, StockMovement.Direction.OUT,
                    take, before, batch.getQtyReserved(), refType, refId,
                    "Reserved for " + refType + " " + refId);

            allocations.add(new AllocationLine(batch.getId(), batch.getBatchNo(), batch.getExpiryDate(),
                    take, batch.getSalePrice(), batch.getMrp(), batch.getGstRate()));
            remaining -= take;
        }

        if (remaining > 0) {
            // Should be unreachable given the pre-check, but never ship a partial reserve.
            throw new BusinessRuleException("INSUFFICIENT_STOCK",
                    medicine.getBrandName() + ": stock changed while allocating. Try again.");
        }

        refreshRollUp(medicineId, warehouseId);
        return allocations;
    }

    /** Converts reservations into an actual stock-out, called on dispatch. */
    @Transactional
    public void deduct(Long batchId, int quantity, String refType, Long refId, String reason) {
        MedicineBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new NotFoundException("Batch", batchId));
        if (batch.isExpired() || batch.getStatus() == MedicineBatch.Status.EXPIRED) {
            throw new BusinessRuleException("BATCH_EXPIRED",
                    "Batch " + batch.getBatchNo() + " has expired and cannot be dispatched");
        }

        if (batch.getQtyAvailable() < quantity) {
            throw new BusinessRuleException("INSUFFICIENT_STOCK",
                    "Batch " + batch.getBatchNo() + " has only " + batch.getQtyAvailable() + " unit(s)");
        }

        int before = batch.getQtyAvailable();
        batch.setQtyAvailable(before - quantity);
        batch.setQtyReserved(Math.max(0, batch.getQtyReserved() - quantity));
        if (batch.getQtyAvailable() == 0) {
            batch.setStatus(MedicineBatch.Status.CONSUMED);
        }
        batchRepository.save(batch);

        recordMovement(batch, StockMovement.MovementType.SALE_OUT, StockMovement.Direction.OUT,
                quantity, before, batch.getQtyAvailable(), refType, refId, reason);

        refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());
        checkLowStock(batch.getMedicineId());
    }

    /** Releases a reservation, called when an order is cancelled before dispatch. */
    @Transactional
    public void releaseReservation(Long batchId, int quantity, String refType, Long refId) {
        MedicineBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new NotFoundException("Batch", batchId));

        int before = batch.getQtyReserved();
        batch.setQtyReserved(Math.max(0, before - quantity));
        batchRepository.save(batch);

        recordMovement(batch, StockMovement.MovementType.RELEASE_RESERVE, StockMovement.Direction.IN,
                quantity, before, batch.getQtyReserved(), refType, refId,
                "Reservation released for " + refType + " " + refId);

        refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());
    }

    /** Puts stock back, called on a return that passed inspection. */
    @Transactional
    public void returnToStock(Long batchId, int quantity, String refType, Long refId, String reason) {
        MedicineBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new NotFoundException("Batch", batchId));

        if (batch.isExpired()) {
            throw new BusinessRuleException("BATCH_EXPIRED",
                    "Batch " + batch.getBatchNo() + " has expired and cannot be restocked");
        }

        int before = batch.getQtyAvailable();
        batch.setQtyAvailable(before + quantity);
        if (batch.getStatus() == MedicineBatch.Status.CONSUMED) {
            batch.setStatus(MedicineBatch.Status.ACTIVE);
        }
        batchRepository.save(batch);

        recordMovement(batch, StockMovement.MovementType.RETURN_IN, StockMovement.Direction.IN,
                quantity, before, batch.getQtyAvailable(), refType, refId, reason);

        refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());
    }

    /** Adds stock when a GRN is posted. */
    @Transactional
    public void receiveIntoBatch(MedicineBatch batch, int quantity, Long goodsReceiptId) {
        int before = batch.getQtyAvailable();
        batch.setQtyAvailable(before + quantity);
        batch.setQtyReceived(batch.getQtyReceived() + quantity);
        batchRepository.save(batch);

        recordMovement(batch, StockMovement.MovementType.PURCHASE_IN, StockMovement.Direction.IN,
                quantity, before, batch.getQtyAvailable(), "GOODS_RECEIPT", goodsReceiptId,
                "Received via GRN " + goodsReceiptId);

        refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());
    }

    // --------------------------------------------------------- adjustments

    /** Manual adjustment with a mandatory reason (blueprint module 13). */
    @Transactional
    public MovementResponse adjust(AdjustmentRequest request) {
        Medicine medicine = requireMedicine(request.medicineId());
        StockMovement.MovementType type = parseMovementType(request.movementType());
        int quantity = Math.abs(request.quantity());

        if (quantity == 0) {
            throw new BusinessRuleException("INVALID_QUANTITY", "Quantity must not be zero");
        }

        MedicineBatch batch;
        if (request.batchId() != null) {
            batch = batchRepository.findByIdForUpdate(request.batchId())
                    .orElseThrow(() -> new NotFoundException("Batch", request.batchId()));
        } else {
            // Without a batch, adjust the earliest-expiry allocatable batch.
            batch = batchRepository.findFefoForUpdate(request.medicineId(), request.warehouseId())
                    .stream().findFirst()
                    .orElseThrow(() -> new BusinessRuleException("NO_BATCH",
                            "No active batch for " + medicine.getBrandName()
                                    + ". Receive stock first."));
        }

        boolean increase = type == StockMovement.MovementType.ADJUSTMENT_IN
                || type == StockMovement.MovementType.OPENING_STOCK
                || type == StockMovement.MovementType.TRANSFER_IN;

        int before = batch.getQtyAvailable();
        if (!increase && before < quantity) {
            throw new BusinessRuleException("INSUFFICIENT_STOCK",
                    "Batch " + batch.getBatchNo() + " has only " + before + " unit(s)");
        }

        batch.setQtyAvailable(increase ? before + quantity : before - quantity);
        if (type == StockMovement.MovementType.DAMAGE) {
            batch.setQtyDamaged(batch.getQtyDamaged() + quantity);
        }
        batchRepository.save(batch);

        StockMovement movement = recordMovement(batch, type,
                increase ? StockMovement.Direction.IN : StockMovement.Direction.OUT,
                quantity, before, batch.getQtyAvailable(), "ADJUSTMENT", null, request.reason());

        refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());
        checkLowStock(batch.getMedicineId());

        auditService.record("MedicineBatch", batch.getId(), AuditLog.Action.UPDATE,
                "%s %d unit(s) of %s (batch %s): %s".formatted(type, quantity,
                        medicine.getBrandName(), batch.getBatchNo(), request.reason()));

        return toMovementResponse(movement);
    }

    /** Writes off a batch after its expiry date, used by the nightly job. */
    @Transactional
    public int writeOffExpired(LocalDate asOf) {
        List<MedicineBatch> expired = batchRepository.findNewlyExpired(asOf);
        int count = 0;

        for (MedicineBatch batch : expired) {
            batch.setStatus(MedicineBatch.Status.EXPIRED);
            int before = batch.getQtyAvailable();
            if (before > 0) {
                recordMovement(batch, StockMovement.MovementType.EXPIRY_WRITE_OFF,
                        StockMovement.Direction.OUT, before, before, 0, "EXPIRY", null,
                        "Expired on " + batch.getExpiryDate());
                batch.setQtyAvailable(0);
                batch.setQtyReserved(0);
            }
            batchRepository.save(batch);
            refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());
            count++;
        }
        if (count > 0) {
            log.info("Expiry write-off for {}: {} batch(es)", asOf, count);
        }
        return count;
    }

    /** Marks a batch recalled; nothing from it can be allocated afterwards. */
    @Transactional
    public BatchResponse recall(Long batchId, String reason) {
        MedicineBatch batch = batchRepository.findByIdForUpdate(batchId)
                .orElseThrow(() -> new NotFoundException("Batch", batchId));

        batch.setStatus(MedicineBatch.Status.RECALLED);
        batch.setRecallReason(reason);
        batch.setRecalledAt(Instant.now());

        int before = batch.getQtyAvailable();
        if (before > 0) {
            recordMovement(batch, StockMovement.MovementType.RECALL_WRITE_OFF,
                    StockMovement.Direction.OUT, before, before, 0, "RECALL", batchId, reason);
            batch.setQtyAvailable(0);
            batch.setQtyReserved(0);
        }
        batchRepository.save(batch);
        refreshRollUp(batch.getMedicineId(), batch.getWarehouseId());

        auditService.recordSensitive("MedicineBatch", batchId, AuditLog.Action.STATUS_CHANGE,
                "Batch " + batch.getBatchNo() + " recalled: " + reason);
        sendInventoryAlert(inventoryAlertRecipients(), Notification.Type.LOW_STOCK,
                "Batch recalled: " + batch.getBatchNo(), reason, "BATCH", batchId);
        return toBatchResponse(batch);
    }

    // ------------------------------------------------------------ queries

    public Page<StockSummaryItem> summary(String term, Long categoryId, String stockStatus,
                                          Pageable pageable) {
        Long tenantId = TenantContext.require();
        return stockSummaryRepository.search(tenantId, blankToNull(term), categoryId,
                        blankToNull(stockStatus), pageable)
                .map(this::toSummaryItem);
    }

    public StockOverview overview() {
        Long tenantId = TenantContext.require();
        return new StockOverview(
                stockSummaryRepository.totalStockValue(tenantId),
                medicineRepository.countByActiveTrueAndDeletedAtIsNull(),
                stockSummaryRepository.countByStatus(tenantId, "LOW"),
                stockSummaryRepository.countByStatus(tenantId, "OUT_OF_STOCK"),
                stockSummaryRepository.findNearExpiry(tenantId).size(),
                batchRepository.findByStatusAndDeletedAtIsNull(MedicineBatch.Status.EXPIRED).size());
    }

    public List<StockSummaryItem> lowStock() {
        return stockSummaryRepository.findLowStock(TenantContext.require()).stream()
                .map(this::toSummaryItem)
                .toList();
    }

    public List<StockSummaryItem> nearExpiry() {
        return stockSummaryRepository.findNearExpiry(TenantContext.require()).stream()
                .map(this::toSummaryItem)
                .toList();
    }

    @Transactional
    public int sendStockAlerts() {
        List<User> recipients = inventoryAlertRecipients();
        int sent = 0;
        for (StockSummaryItem item : lowStock()) {
            String title = (item.totalAvailable() == 0 ? "Out of stock: " : "Low stock: ") + item.brandName();
            String body = "%d unit(s) in stock, threshold is %d"
                    .formatted(item.totalAvailable(), item.lowStockThreshold());
            sent += sendInventoryAlert(recipients, Notification.Type.LOW_STOCK,
                    title, body, "MEDICINE", item.medicineId());
        }
        for (StockSummaryItem item : nearExpiry()) {
            int expiring = item.qtyExpiring30d() + item.qtyExpiring60d() + item.qtyExpiring90d();
            String body = "%d unit(s) expire within 90 days".formatted(expiring);
            sent += sendInventoryAlert(recipients, Notification.Type.NEAR_EXPIRY,
                    "Near expiry: " + item.brandName(), body, "MEDICINE", item.medicineId());
        }
        return sent;
    }

    public Page<BatchResponse> expiringBetween(LocalDate from, LocalDate to, Pageable pageable) {
        return batchRepository.findExpiringBetween(from, to, pageable).map(this::toBatchResponse);
    }

    public List<BatchResponse> batchesOf(Long medicineId) {
        return batchRepository.findByMedicineIdAndDeletedAtIsNullOrderByExpiryDateAsc(medicineId)
                .stream()
                .map(this::toBatchResponse)
                .toList();
    }

    public Page<MovementResponse> movements(Long medicineId, Long warehouseId, String movementType,
                                            Instant from, Instant to, Pageable pageable) {
        Instant start = from == null ? Instant.now().minusSeconds(30L * 86400) : from;
        Instant end = to == null ? Instant.now() : to;
        StockMovement.MovementType type = movementType == null || movementType.isBlank()
                ? null : parseMovementType(movementType);
        return movementRepository.search(medicineId, warehouseId, type, start, end, pageable)
                .map(this::toMovementResponse);
    }

    /** Available sellable quantity, used by the order screen before saving. */
    public int availableQuantity(Long medicineId) {
        return batchRepository.findByMedicineIdAndDeletedAtIsNullOrderByExpiryDateAsc(medicineId)
                .stream()
                .filter(MedicineBatch::isAllocatable)
                .mapToInt(MedicineBatch::sellableQuantity)
                .sum();
    }

    public Optional<StockSummaryView> summaryOf(Long medicineId) {
        return stockSummaryRepository.findOne(TenantContext.require(), medicineId);
    }

    // ------------------------------------------------------------ internal

    private StockMovement recordMovement(MedicineBatch batch, StockMovement.MovementType type,
                                         StockMovement.Direction direction, int quantity,
                                         int before, int after, String refType, Long refId,
                                         String reason) {
        StockMovement movement = StockMovement.of(batch.getMedicineId(), batch.getId(),
                batch.getWarehouseId(), type, direction, quantity, before, after);
        movement.setRate(batch.getPurchaseRate());
        movement.setValue(batch.getPurchaseRate().multiply(BigDecimal.valueOf(quantity)));
        movement.setRefType(refType);
        movement.setRefId(refId);
        movement.setReason(reason);
        movement.setPerformedBy(SecurityUtils.currentUserId());
        return movementRepository.save(movement);
    }

    /**
     * Recomputes the per-medicine, per-warehouse roll-up from the batches. This
     * is what keeps "total stock" equal to "sum of batch stock".
     */
    private void refreshRollUp(Long medicineId, Long warehouseId) {
        List<MedicineBatch> batches = batchRepository
                .findByMedicineIdAndDeletedAtIsNullOrderByExpiryDateAsc(medicineId);

        java.util.Map<Long, List<MedicineBatch>> byWarehouse = new java.util.HashMap<>();
        batches.forEach(batch -> byWarehouse
                .computeIfAbsent(batch.getWarehouseId(), key -> new ArrayList<>())
                .add(batch));

        java.util.Set<Long> warehouseIds = new java.util.HashSet<>(byWarehouse.keySet());
        if (warehouseId != null) {
            warehouseIds.add(warehouseId);
        }

        for (Long id : warehouseIds) {
            List<MedicineBatch> warehouseBatches = byWarehouse.getOrDefault(id, List.of());
            int available = warehouseBatches.stream()
                    .filter(batch -> batch.getStatus() == MedicineBatch.Status.ACTIVE)
                    .mapToInt(MedicineBatch::getQtyAvailable)
                    .sum();
            int reserved = warehouseBatches.stream()
                    .filter(batch -> batch.getStatus() == MedicineBatch.Status.ACTIVE)
                    .mapToInt(MedicineBatch::getQtyReserved)
                    .sum();
            BigDecimal value = warehouseBatches.stream()
                    .filter(batch -> batch.getStatus() == MedicineBatch.Status.ACTIVE)
                    .map(batch -> batch.getPurchaseRate()
                            .multiply(BigDecimal.valueOf(batch.getQtyAvailable())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            InventoryStock stock = inventoryStockRepository
                    .findByMedicineIdAndWarehouseIdAndDeletedAtIsNull(medicineId, id)
                    .orElseGet(InventoryStock::new);
            stock.setMedicineId(medicineId);
            stock.setWarehouseId(id);
            stock.setQtyAvailable(available);
            stock.setQtyReserved(reserved);
            stock.setStockValue(value);
            stock.setLastMovementAt(Instant.now());
            inventoryStockRepository.save(stock);
        }
    }

    /** Notifies the inventory team once a medicine crosses its low-stock threshold. */
    private void checkLowStock(Long medicineId) {
        Medicine medicine = medicineRepository.findByIdAndDeletedAtIsNull(medicineId).orElse(null);
        if (medicine == null) {
            return;
        }
        int available = availableQuantity(medicineId);
        if (available > medicine.getLowStockThreshold()) {
            return;
        }
        String title = available == 0
                ? "Out of stock: " + medicine.getBrandName()
                : "Low stock: " + medicine.getBrandName();
        sendInventoryAlert(inventoryAlertRecipients(), Notification.Type.LOW_STOCK, title,
                "%d unit(s) left, threshold is %d".formatted(available, medicine.getLowStockThreshold()),
                "MEDICINE", medicineId);
    }

    private List<User> inventoryAlertRecipients() {
        return userRepository.findActiveByRoleCodes(
                List.of("INVENTORY_MANAGER", "PHARMACIST", "ADMIN"));
    }

    private int sendInventoryAlert(List<User> recipients, Notification.Type type,
                                   String title, String body, String refType, Long refId) {
        int titleLength = title.codePointCount(0, title.length());
        String notificationTitle = title.substring(0, title.offsetByCodePoints(0, Math.min(200, titleLength)));
        int sent = 0;
        for (User user : recipients) {
            if (notificationService.notifyOncePerDay(user.getId(), type, notificationTitle, body,
                    refType, refId, "/inventory/summary")) {
                sent++;
            }
        }
        return sent;
    }

    private Medicine requireMedicine(Long medicineId) {
        return medicineRepository.findByIdAndDeletedAtIsNull(medicineId)
                .orElseThrow(() -> new NotFoundException("Medicine", medicineId));
    }

    private StockMovement.MovementType parseMovementType(String raw) {
        try {
            return StockMovement.MovementType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_MOVEMENT_TYPE",
                    "Movement type must be one of ADJUSTMENT_IN, ADJUSTMENT_OUT, DAMAGE, "
                            + "TRANSFER_IN, TRANSFER_OUT, OPENING_STOCK");
        }
    }

    // ------------------------------------------------------------ mapping

    public BatchResponse toBatchResponse(MedicineBatch batch) {
        String medicineName = medicineRepository.findByIdAndDeletedAtIsNull(batch.getMedicineId())
                .map(Medicine::getBrandName).orElse(null);
        String warehouseName = warehouseRepository.findByIdAndDeletedAtIsNull(batch.getWarehouseId())
                .map(Warehouse::getName).orElse(null);

        return new BatchResponse(batch.getId(), batch.getMedicineId(), medicineName, batch.getBatchNo(),
                batch.getMfgDate(), batch.getExpiryDate(), batch.daysToExpiry(),
                batch.getPurchaseRate(), batch.getMrp(), batch.getSalePrice(), batch.getGstRate(),
                batch.getQtyReceived(), batch.getQtyAvailable(), batch.getQtyReserved(),
                batch.sellableQuantity(), batch.getSupplierId(), null, batch.getWarehouseId(),
                warehouseName, batch.getStatus().name(), expiryBucket(batch));
    }

    private String expiryBucket(MedicineBatch batch) {
        if (batch.getStatus() == MedicineBatch.Status.RECALLED) {
            return "RECALLED";
        }
        long days = batch.daysToExpiry();
        if (days <= 0) {
            return "EXPIRED";
        }
        if (days <= 30) {
            return "EXPIRY_30";
        }
        if (days <= 60) {
            return "EXPIRY_60";
        }
        if (days <= 90) {
            return "EXPIRY_90";
        }
        return "OK";
    }

    private StockSummaryItem toSummaryItem(StockSummaryView view) {
        return new StockSummaryItem(view.getMedicineId(), view.getSku(), view.getBrandName(),
                view.getGenericName(), view.getForm(), view.getStrength(), view.getScheduleType(),
                view.getMrp(), orZero(view.getLowStockThreshold()), orZero(view.getTotalAvailable()),
                orZero(view.getTotalReserved()), orZero(view.getTotalSellable()),
                view.getStockValueAtCost(), view.getStockValueAtMrp(), orZero(view.getBatchCount()),
                view.getEarliestExpiry(), orZero(view.getQtyExpiring30d()),
                orZero(view.getQtyExpiring60d()), orZero(view.getQtyExpiring90d()),
                orZero(view.getQtyExpired()), view.getStockStatus());
    }

    private MovementResponse toMovementResponse(StockMovement movement) {
        String medicineName = medicineRepository.findByIdAndDeletedAtIsNull(movement.getMedicineId())
                .map(Medicine::getBrandName).orElse(null);
        String batchNo = movement.getBatchId() == null ? null
                : batchRepository.findByIdAndDeletedAtIsNull(movement.getBatchId())
                        .map(MedicineBatch::getBatchNo).orElse(null);
        String performedBy = movement.getPerformedBy() == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(movement.getPerformedBy())
                        .map(User::getName).orElse(null);

        return new MovementResponse(movement.getId(), movement.getMedicineId(), medicineName,
                movement.getBatchId(), batchNo, movement.getWarehouseId(),
                movement.getMovementType().name(), movement.getDirection().name(),
                movement.getQuantity(), movement.getQtyBefore(), movement.getQtyAfter(),
                movement.getRate(), movement.getValue(), movement.getRefType(), movement.getRefId(),
                movement.getReason(), performedBy, movement.getMovedAt());
    }

    private int orZero(Integer value) {
        return value == null ? 0 : value;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
