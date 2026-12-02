package com.agency.crm.inventory.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.util.GstCalculator;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.inventory.dto.InventoryDtos.BatchResponse;
import com.agency.crm.inventory.dto.InventoryDtos.GrnItemRequest;
import com.agency.crm.inventory.dto.InventoryDtos.GrnRequest;
import com.agency.crm.inventory.dto.InventoryDtos.GrnResponse;
import com.agency.crm.inventory.dto.InventoryDtos.PurchaseOrderItemRequest;
import com.agency.crm.inventory.dto.InventoryDtos.PurchaseOrderItemResponse;
import com.agency.crm.inventory.dto.InventoryDtos.PurchaseOrderRequest;
import com.agency.crm.inventory.dto.InventoryDtos.PurchaseOrderResponse;
import com.agency.crm.inventory.dto.InventoryDtos.SupplierRequest;
import com.agency.crm.inventory.dto.InventoryDtos.SupplierResponse;
import com.agency.crm.inventory.dto.InventoryDtos.WarehouseRequest;
import com.agency.crm.inventory.dto.InventoryDtos.WarehouseResponse;
import com.agency.crm.inventory.entity.GoodsReceipt;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.entity.MedicineBatch;
import com.agency.crm.inventory.entity.PurchaseOrder;
import com.agency.crm.inventory.entity.PurchaseOrderItem;
import com.agency.crm.inventory.entity.Supplier;
import com.agency.crm.inventory.entity.Warehouse;
import com.agency.crm.inventory.repository.GoodsReceiptRepository;
import com.agency.crm.inventory.repository.MedicineBatchRepository;
import com.agency.crm.inventory.repository.MedicineRepository;
import com.agency.crm.inventory.repository.PurchaseOrderItemRepository;
import com.agency.crm.inventory.repository.PurchaseOrderRepository;
import com.agency.crm.inventory.repository.SupplierRepository;
import com.agency.crm.inventory.repository.WarehouseRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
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
 * Suppliers, warehouses, purchase orders and goods receipts
 * (blueprint module 13).
 *
 * <p>Posting a GRN is the only path that creates batches and adds stock, and it
 * refuses an expiry date in the past so expired goods never enter inventory.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PurchaseService {

    private final SupplierRepository supplierRepository;
    private final WarehouseRepository warehouseRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final PurchaseOrderItemRepository purchaseOrderItemRepository;
    private final GoodsReceiptRepository goodsReceiptRepository;
    private final MedicineBatchRepository batchRepository;
    private final MedicineRepository medicineRepository;
    private final StockService stockService;
    private final DocumentNumberService documentNumberService;
    private final AuditService auditService;

    // ----------------------------------------------------------- suppliers

    public Page<SupplierResponse> suppliers(Pageable pageable) {
        return supplierRepository.findByDeletedAtIsNull(pageable).map(this::toSupplierResponse);
    }

    public List<SupplierResponse> activeSuppliers() {
        return supplierRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc().stream()
                .map(this::toSupplierResponse)
                .toList();
    }

    @Transactional
    public SupplierResponse createSupplier(SupplierRequest request) {
        String code = request.code().trim().toUpperCase();
        if (supplierRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A supplier with code " + code + " already exists");
        }
        Supplier supplier = new Supplier();
        supplier.setCode(code);
        applySupplier(supplier, request);
        return toSupplierResponse(supplierRepository.save(supplier));
    }

    @Transactional
    public SupplierResponse updateSupplier(Long id, SupplierRequest request) {
        Supplier supplier = supplierRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Supplier", id));
        applySupplier(supplier, request);
        return toSupplierResponse(supplierRepository.save(supplier));
    }

    private void applySupplier(Supplier supplier, SupplierRequest request) {
        supplier.setName(request.name().trim());
        supplier.setContactPerson(request.contactPerson());
        supplier.setPhone(request.phone());
        supplier.setAltPhone(request.altPhone());
        supplier.setEmail(request.email());
        supplier.setGstin(blankToNull(request.gstin()));
        supplier.setPan(blankToNull(request.pan()));
        supplier.setDrugLicenseNo(request.drugLicenseNo());
        supplier.setLicenseExpiry(request.licenseExpiry());
        supplier.setAddress(request.address());
        supplier.setCity(request.city());
        supplier.setState(request.state());
        supplier.setStateCode(blankToNull(request.stateCode()));
        supplier.setPincode(blankToNull(request.pincode()));
        supplier.setPaymentTerms(request.paymentTerms());
        supplier.setCreditDays(request.creditDays());
        supplier.setActive(request.active());
    }

    // ---------------------------------------------------------- warehouses

    public List<WarehouseResponse> warehouses(boolean activeOnly) {
        List<Warehouse> warehouses = activeOnly
                ? warehouseRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                : warehouseRepository.findByDeletedAtIsNullOrderByNameAsc();
        return warehouses.stream().map(this::toWarehouseResponse).toList();
    }

    @Transactional
    public WarehouseResponse createWarehouse(WarehouseRequest request) {
        String code = request.code().trim().toUpperCase();
        if (warehouseRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A warehouse with code " + code + " already exists");
        }
        Warehouse warehouse = new Warehouse();
        warehouse.setCode(code);
        applyWarehouse(warehouse, request);
        Warehouse saved = warehouseRepository.save(warehouse);
        if (saved.isDefaultWarehouse()) {
            clearOtherDefaultWarehouses(saved.getId());
        }
        return toWarehouseResponse(saved);
    }

    @Transactional
    public WarehouseResponse updateWarehouse(Long id, WarehouseRequest request) {
        Warehouse warehouse = warehouseRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Warehouse", id));
        applyWarehouse(warehouse, request);
        Warehouse saved = warehouseRepository.save(warehouse);
        if (saved.isDefaultWarehouse()) {
            clearOtherDefaultWarehouses(id);
        }
        return toWarehouseResponse(saved);
    }

    private void applyWarehouse(Warehouse warehouse, WarehouseRequest request) {
        warehouse.setName(request.name().trim());
        warehouse.setWarehouseType(Warehouse.WarehouseType.valueOf(
                request.warehouseType().trim().toUpperCase()));
        warehouse.setBranchId(request.branchId());
        warehouse.setAddress(request.address());
        warehouse.setCity(request.city());
        warehouse.setState(request.state());
        warehouse.setPincode(blankToNull(request.pincode()));
        warehouse.setInchargeUserId(request.inchargeUserId());
        warehouse.setDrugLicenseNo(request.drugLicenseNo());
        warehouse.setColdChain(request.coldChain());
        warehouse.setDefaultWarehouse(request.defaultWarehouse());
        warehouse.setActive(request.active());
    }

    private void clearOtherDefaultWarehouses(Long keepId) {
        warehouseRepository.findByDeletedAtIsNullOrderByNameAsc().stream()
                .filter(warehouse -> warehouse.isDefaultWarehouse()
                        && !warehouse.getId().equals(keepId))
                .forEach(warehouse -> {
                    warehouse.setDefaultWarehouse(false);
                    warehouseRepository.save(warehouse);
                });
    }

    public Warehouse defaultWarehouse() {
        return warehouseRepository.findFirstByDefaultWarehouseTrueAndDeletedAtIsNull()
                .or(() -> warehouseRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                        .stream().findFirst())
                .orElseThrow(() -> new BusinessRuleException("NO_WAREHOUSE",
                        "Create a warehouse before receiving or selling stock"));
    }

    // ----------------------------------------------------- purchase orders

    public Page<PurchaseOrderResponse> purchaseOrders(Long supplierId, PurchaseOrder.Status status,
                                                      Pageable pageable) {
        return purchaseOrderRepository.search(supplierId, status, pageable)
                .map(order -> toPurchaseOrderResponse(order, true));
    }

    public PurchaseOrderResponse purchaseOrder(Long id) {
        return toPurchaseOrderResponse(requirePurchaseOrder(id), true);
    }

    @Transactional
    public PurchaseOrderResponse createPurchaseOrder(PurchaseOrderRequest request) {
        Supplier supplier = supplierRepository.findByIdAndDeletedAtIsNull(request.supplierId())
                .orElseThrow(() -> new NotFoundException("Supplier", request.supplierId()));
        if (!supplier.isLicenceValid()) {
            throw new BusinessRuleException("SUPPLIER_LICENCE_EXPIRED",
                    "The drug licence for " + supplier.getName() + " expired on "
                            + supplier.getLicenseExpiry());
        }
        warehouseRepository.findByIdAndDeletedAtIsNull(request.warehouseId())
                .orElseThrow(() -> new NotFoundException("Warehouse", request.warehouseId()));

        PurchaseOrder order = new PurchaseOrder();
        order.setPoNo(documentNumberService.next("PO", "PO"));
        order.setSupplierId(supplier.getId());
        order.setWarehouseId(request.warehouseId());
        order.setPoDate(request.poDate() == null ? LocalDate.now() : request.poDate());
        order.setExpectedDate(request.expectedDate());
        order.setDiscountAmount(MoneyUtil.nullSafe(request.discountAmount()));
        order.setNotes(request.notes());
        PurchaseOrder saved = purchaseOrderRepository.save(order);

        List<PurchaseOrderItem> items = new ArrayList<>();
        for (PurchaseOrderItemRequest itemRequest : request.items()) {
            Medicine medicine = medicineRepository.findByIdAndDeletedAtIsNull(itemRequest.medicineId())
                    .orElseThrow(() -> new NotFoundException("Medicine", itemRequest.medicineId()));

            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setPurchaseOrderId(saved.getId());
            item.setMedicineId(medicine.getId());
            item.setQuantity(itemRequest.quantity());
            item.setFreeQuantity(itemRequest.freeQuantity());
            item.setPurchaseRate(MoneyUtil.scale(itemRequest.purchaseRate()));
            item.setMrp(MoneyUtil.nullSafe(itemRequest.mrp()).signum() == 0
                    ? medicine.getMrp() : MoneyUtil.scale(itemRequest.mrp()));
            item.setDiscountPercent(MoneyUtil.nullSafe(itemRequest.discountPercent()));
            item.setGstRate(itemRequest.gstRate() == null
                    ? medicine.getGstRate() : itemRequest.gstRate());

            BigDecimal taxable = GstCalculator.taxableValue(
                    BigDecimal.valueOf(item.getQuantity()), item.getPurchaseRate(),
                    item.getDiscountPercent(), BigDecimal.ZERO);
            GstCalculator.TaxSplit split = GstCalculator.split(taxable, item.getGstRate(), false);
            item.setTaxAmount(split.totalTax());
            item.setLineTotal(split.lineTotal());
            items.add(item);
        }
        purchaseOrderItemRepository.saveAll(items);

        recalculatePurchaseOrder(saved, items);
        purchaseOrderRepository.save(saved);

        auditService.record("PurchaseOrder", saved.getId(), AuditLog.Action.CREATE,
                "Created PO " + saved.getPoNo() + " for " + supplier.getName());
        return toPurchaseOrderResponse(saved, true);
    }

    @Transactional
    public PurchaseOrderResponse approvePurchaseOrder(Long id) {
        PurchaseOrder order = requirePurchaseOrder(id);
        if (order.getStatus() != PurchaseOrder.Status.DRAFT) {
            throw new BusinessRuleException("PO_NOT_DRAFT",
                    "Only a draft purchase order can be approved");
        }
        order.setStatus(PurchaseOrder.Status.SENT);
        order.setApprovedBy(SecurityUtils.currentUserId());
        order.setApprovedAt(Instant.now());
        PurchaseOrder saved = purchaseOrderRepository.save(order);
        auditService.record("PurchaseOrder", id, AuditLog.Action.APPROVE,
                "Approved PO " + order.getPoNo());
        return toPurchaseOrderResponse(saved, true);
    }

    @Transactional
    public PurchaseOrderResponse cancelPurchaseOrder(Long id, String reason) {
        PurchaseOrder order = requirePurchaseOrder(id);
        if (order.getStatus() == PurchaseOrder.Status.RECEIVED) {
            throw new BusinessRuleException("PO_RECEIVED",
                    "This purchase order has already been received");
        }
        order.setStatus(PurchaseOrder.Status.CANCELLED);
        order.setNotes((order.getNotes() == null ? "" : order.getNotes() + "\n")
                + "Cancelled: " + reason);
        PurchaseOrder saved = purchaseOrderRepository.save(order);
        auditService.record("PurchaseOrder", id, AuditLog.Action.CANCEL, reason);
        return toPurchaseOrderResponse(saved, true);
    }

    private void recalculatePurchaseOrder(PurchaseOrder order, List<PurchaseOrderItem> items) {
        BigDecimal subtotal = items.stream()
                .map(item -> item.getLineTotal().subtract(item.getTaxAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = items.stream()
                .map(PurchaseOrderItem::getTaxAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        order.setSubtotal(MoneyUtil.scale(subtotal));
        order.setTaxAmount(MoneyUtil.scale(tax));
        order.setTotal(MoneyUtil.scale(subtotal.add(tax).subtract(order.getDiscountAmount())));
    }

    // ------------------------------------------------------ goods receipts

    public Page<GrnResponse> goodsReceipts(Pageable pageable) {
        return goodsReceiptRepository.findByDeletedAtIsNullOrderByReceivedOnDesc(pageable)
                .map(grn -> toGrnResponse(grn, false));
    }

    public GrnResponse goodsReceipt(Long id) {
        return toGrnResponse(requireGrn(id), true);
    }

    /**
     * Creates a GRN and posts it: batches are created or topped up and stock
     * goes in. An expiry date in the past is refused.
     */
    @Transactional
    public GrnResponse receiveGoods(GrnRequest request) {
        Supplier supplier = supplierRepository.findByIdAndDeletedAtIsNull(request.supplierId())
                .orElseThrow(() -> new NotFoundException("Supplier", request.supplierId()));
        Warehouse warehouse = warehouseRepository.findByIdAndDeletedAtIsNull(request.warehouseId())
                .orElseThrow(() -> new NotFoundException("Warehouse", request.warehouseId()));

        PurchaseOrder purchaseOrder = request.purchaseOrderId() == null ? null
                : requirePurchaseOrder(request.purchaseOrderId());
        if (purchaseOrder != null && purchaseOrder.getStatus() == PurchaseOrder.Status.CANCELLED) {
            throw new BusinessRuleException("PO_CANCELLED",
                    "Purchase order " + purchaseOrder.getPoNo() + " is cancelled");
        }

        GoodsReceipt grn = new GoodsReceipt();
        grn.setGrnNo(documentNumberService.next("GRN", "GRN"));
        grn.setPurchaseOrderId(request.purchaseOrderId());
        grn.setSupplierId(supplier.getId());
        grn.setWarehouseId(warehouse.getId());
        grn.setReceivedOn(request.receivedOn() == null ? LocalDate.now() : request.receivedOn());
        grn.setSupplierInvoiceNo(request.supplierInvoiceNo());
        grn.setSupplierInvoiceDate(request.supplierInvoiceDate());
        grn.setSupplierInvoiceFileId(request.supplierInvoiceFileId());
        grn.setNotes(request.notes());
        grn.setReceivedBy(SecurityUtils.currentUserId());
        GoodsReceipt savedGrn = goodsReceiptRepository.save(grn);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal taxTotal = BigDecimal.ZERO;
        int totalQuantity = 0;

        for (GrnItemRequest item : request.items()) {
            Medicine medicine = medicineRepository.findByIdAndDeletedAtIsNull(item.medicineId())
                    .orElseThrow(() -> new NotFoundException("Medicine", item.medicineId()));

            if (!item.expiryDate().isAfter(LocalDate.now())) {
                throw new BusinessRuleException("BATCH_EXPIRED",
                        "%s batch %s expires on %s, which is not in the future"
                                .formatted(medicine.getBrandName(), item.batchNo(),
                                        item.expiryDate()));
            }
            if (item.mfgDate() != null && !item.mfgDate().isBefore(item.expiryDate())) {
                throw new BusinessRuleException("INVALID_BATCH_DATES",
                        "Manufacturing date must be before the expiry date");
            }
            if (medicine.isColdChain() && !warehouse.isColdChain()) {
                throw new BusinessRuleException("COLD_CHAIN_REQUIRED",
                        medicine.getBrandName() + " needs cold-chain storage, but "
                                + warehouse.getName() + " has none");
            }

            int quantity = item.quantity() + item.freeQuantity();

            MedicineBatch batch = batchRepository
                    .findByMedicineIdAndBatchNoAndWarehouseIdAndDeletedAtIsNull(
                            medicine.getId(), item.batchNo().trim(), warehouse.getId())
                    .orElseGet(MedicineBatch::new);

            boolean newBatch = batch.getId() == null;
            if (newBatch) {
                batch.setMedicineId(medicine.getId());
                batch.setBatchNo(item.batchNo().trim());
                batch.setWarehouseId(warehouse.getId());
                batch.setMfgDate(item.mfgDate());
                batch.setExpiryDate(item.expiryDate());
                batch.setSupplierId(supplier.getId());
                batch.setGoodsReceiptId(savedGrn.getId());
                batch.setStatus(MedicineBatch.Status.ACTIVE);
            } else if (!batch.getExpiryDate().isEqual(item.expiryDate())) {
                throw new BusinessRuleException("BATCH_EXPIRY_MISMATCH",
                        "Batch %s already exists with expiry %s".formatted(
                                batch.getBatchNo(), batch.getExpiryDate()));
            }

            batch.setPurchaseRate(MoneyUtil.scale(item.purchaseRate()));
            batch.setMrp(MoneyUtil.scale(item.mrp()));
            batch.setSalePrice(MoneyUtil.nullSafe(item.salePrice()).signum() == 0
                    ? MoneyUtil.scale(item.mrp()) : MoneyUtil.scale(item.salePrice()));
            batch.setGstRate(item.gstRate() == null ? medicine.getGstRate() : item.gstRate());
            MedicineBatch savedBatch = batchRepository.save(batch);

            stockService.receiveIntoBatch(savedBatch, quantity, savedGrn.getId());

            BigDecimal taxable = BigDecimal.valueOf(item.quantity())
                    .multiply(MoneyUtil.scale(item.purchaseRate()));
            GstCalculator.TaxSplit split = GstCalculator.split(taxable, savedBatch.getGstRate(), false);
            subtotal = subtotal.add(taxable);
            taxTotal = taxTotal.add(split.totalTax());
            totalQuantity += quantity;

            if (purchaseOrder != null) {
                purchaseOrderItemRepository
                        .findByPurchaseOrderIdAndMedicineIdAndDeletedAtIsNull(
                                purchaseOrder.getId(), medicine.getId())
                        .ifPresent(poItem -> {
                            poItem.setReceivedQuantity(poItem.getReceivedQuantity() + item.quantity()
                                    + item.freeQuantity());
                            purchaseOrderItemRepository.save(poItem);
                        });
            }
        }

        savedGrn.setTotalItems(request.items().size());
        savedGrn.setTotalQuantity(totalQuantity);
        savedGrn.setSubtotal(MoneyUtil.scale(subtotal));
        savedGrn.setTaxAmount(MoneyUtil.scale(taxTotal));
        savedGrn.setTotal(MoneyUtil.scale(subtotal.add(taxTotal)));
        savedGrn.setStatus(GoodsReceipt.Status.POSTED);
        savedGrn.setPostedAt(Instant.now());
        goodsReceiptRepository.save(savedGrn);

        if (purchaseOrder != null) {
            updatePurchaseOrderStatus(purchaseOrder);
        }

        auditService.record("GoodsReceipt", savedGrn.getId(), AuditLog.Action.CREATE,
                "Posted GRN %s: %d item(s), %d unit(s) into %s".formatted(savedGrn.getGrnNo(),
                        savedGrn.getTotalItems(), totalQuantity, warehouse.getName()));
        return toGrnResponse(savedGrn, true);
    }

    private void updatePurchaseOrderStatus(PurchaseOrder order) {
        List<PurchaseOrderItem> items = purchaseOrderItemRepository
                .findByPurchaseOrderIdAndDeletedAtIsNull(order.getId());
        boolean allReceived = items.stream().allMatch(item -> item.pendingQuantity() == 0);
        boolean anyReceived = items.stream().anyMatch(item -> item.getReceivedQuantity() > 0);

        order.setStatus(allReceived ? PurchaseOrder.Status.RECEIVED
                : anyReceived ? PurchaseOrder.Status.PARTIALLY_RECEIVED
                : order.getStatus());
        purchaseOrderRepository.save(order);
    }

    // ------------------------------------------------------------ mapping

    private PurchaseOrder requirePurchaseOrder(Long id) {
        return purchaseOrderRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Purchase order", id));
    }

    private GoodsReceipt requireGrn(Long id) {
        return goodsReceiptRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Goods receipt", id));
    }

    private SupplierResponse toSupplierResponse(Supplier supplier) {
        return new SupplierResponse(supplier.getId(), supplier.getCode(), supplier.getName(),
                supplier.getContactPerson(), supplier.getPhone(), supplier.getEmail(),
                supplier.getGstin(), supplier.getDrugLicenseNo(), supplier.getLicenseExpiry(),
                supplier.isLicenceValid(), supplier.getCity(), supplier.getState(),
                supplier.getCreditDays(), supplier.isActive());
    }

    private WarehouseResponse toWarehouseResponse(Warehouse warehouse) {
        return new WarehouseResponse(warehouse.getId(), warehouse.getCode(), warehouse.getName(),
                warehouse.getWarehouseType().name(), warehouse.getBranchId(), warehouse.getCity(),
                warehouse.getInchargeUserId(), null, warehouse.isColdChain(),
                warehouse.isDefaultWarehouse(), warehouse.isActive());
    }

    private PurchaseOrderResponse toPurchaseOrderResponse(PurchaseOrder order, boolean withItems) {
        String supplierName = supplierRepository.findByIdAndDeletedAtIsNull(order.getSupplierId())
                .map(Supplier::getName).orElse(null);
        String warehouseName = warehouseRepository.findByIdAndDeletedAtIsNull(order.getWarehouseId())
                .map(Warehouse::getName).orElse(null);

        List<PurchaseOrderItemResponse> items = !withItems ? List.of()
                : purchaseOrderItemRepository.findByPurchaseOrderIdAndDeletedAtIsNull(order.getId())
                        .stream()
                        .map(item -> new PurchaseOrderItemResponse(item.getId(), item.getMedicineId(),
                                medicineRepository.findByIdAndDeletedAtIsNull(item.getMedicineId())
                                        .map(Medicine::getBrandName).orElse(null),
                                item.getQuantity(), item.getReceivedQuantity(), item.getFreeQuantity(),
                                item.pendingQuantity(), item.getPurchaseRate(), item.getMrp(),
                                item.getDiscountPercent(), item.getGstRate(), item.getTaxAmount(),
                                item.getLineTotal()))
                        .toList();

        return new PurchaseOrderResponse(order.getId(), order.getPoNo(), order.getSupplierId(),
                supplierName, order.getWarehouseId(), warehouseName, order.getPoDate(),
                order.getExpectedDate(), order.getSubtotal(), order.getDiscountAmount(),
                order.getTaxAmount(), order.getTotal(), order.getStatus().name(),
                order.getPaymentStatus().name(), order.getNotes(), items);
    }

    private GrnResponse toGrnResponse(GoodsReceipt grn, boolean withBatches) {
        String supplierName = supplierRepository.findByIdAndDeletedAtIsNull(grn.getSupplierId())
                .map(Supplier::getName).orElse(null);
        String warehouseName = warehouseRepository.findByIdAndDeletedAtIsNull(grn.getWarehouseId())
                .map(Warehouse::getName).orElse(null);

        List<BatchResponse> batches = !withBatches ? List.of()
                : batchRepository.findByGoodsReceiptIdAndDeletedAtIsNull(grn.getId()).stream()
                        .map(stockService::toBatchResponse)
                        .toList();

        return new GrnResponse(grn.getId(), grn.getGrnNo(), grn.getPurchaseOrderId(),
                grn.getSupplierId(), supplierName, grn.getWarehouseId(), warehouseName,
                grn.getReceivedOn(), grn.getSupplierInvoiceNo(), grn.getTotalItems(),
                grn.getTotalQuantity(), grn.getSubtotal(), grn.getTaxAmount(), grn.getTotal(),
                grn.getStatus().name(), grn.getPostedAt(), batches);
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
    }
}
