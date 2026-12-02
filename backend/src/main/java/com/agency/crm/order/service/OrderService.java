package com.agency.crm.order.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.util.GstCalculator;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.inventory.dto.InventoryDtos.AllocationLine;
import com.agency.crm.inventory.entity.Medicine;
import com.agency.crm.inventory.service.MedicineService;
import com.agency.crm.inventory.service.PurchaseService;
import com.agency.crm.inventory.service.StockService;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.order.dto.OrderDtos.CancelOrderRequest;
import com.agency.crm.order.dto.OrderDtos.CreateOrderRequest;
import com.agency.crm.order.dto.OrderDtos.OrderItemRequest;
import com.agency.crm.order.dto.OrderDtos.OrderItemResponse;
import com.agency.crm.order.dto.OrderDtos.OrderListItem;
import com.agency.crm.order.dto.OrderDtos.OrderPreview;
import com.agency.crm.order.dto.OrderDtos.OrderResponse;
import com.agency.crm.order.dto.OrderDtos.OrderStatusHistoryItem;
import com.agency.crm.order.dto.OrderDtos.PaymentRequest;
import com.agency.crm.order.dto.OrderDtos.PaymentResponse;
import com.agency.crm.order.dto.OrderDtos.PreviewLine;
import com.agency.crm.order.dto.OrderDtos.UpdateStatusRequest;
import com.agency.crm.order.entity.Coupon;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.entity.OrderInvoice;
import com.agency.crm.order.entity.OrderItem;
import com.agency.crm.order.event.OrderDeliveredEvent;
import com.agency.crm.support.service.ControlledDrugRegisterService;
import com.agency.crm.order.entity.OrderPayment;
import com.agency.crm.order.entity.OrderStatusHistory;
import com.agency.crm.order.repository.CouponRepository;
import com.agency.crm.order.repository.OrderInvoiceRepository;
import com.agency.crm.order.repository.OrderItemRepository;
import com.agency.crm.order.repository.OrderPaymentRepository;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.order.repository.OrderStatusHistoryRepository;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.entity.PatientAddress;
import com.agency.crm.patient.repository.PatientAddressRepository;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.prescription.dto.PrescriptionDtos.RxCheckResult;
import com.agency.crm.prescription.service.PrescriptionService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import com.agency.crm.system.service.SettingsService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Orders (blueprint module 14).
 *
 * <p>Order creation ties the pharmacy rules together:
 * <ol>
 *   <li>the Rx gate blocks Schedule H / H1 items without a verified prescription</li>
 *   <li>stock is FEFO allocated and reserved, so nothing oversells</li>
 *   <li>GST is split per line into CGST+SGST or IGST by place of supply</li>
 * </ol>
 *
 * <p>Status moves are manual and validated: stock is deducted on dispatch and
 * released on cancellation, and the move is recorded in the status history.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class OrderService {

    /** Legal status moves. Anything else is refused. */
    private static final Map<Order.Status, EnumSet<Order.Status>> ALLOWED_MOVES = Map.of(
            Order.Status.CREATED, EnumSet.of(Order.Status.RX_PENDING, Order.Status.RX_VERIFIED,
                    Order.Status.PACKED, Order.Status.CANCELLED),
            Order.Status.RX_PENDING, EnumSet.of(Order.Status.RX_VERIFIED, Order.Status.CANCELLED),
            Order.Status.RX_VERIFIED, EnumSet.of(Order.Status.PACKED, Order.Status.CANCELLED),
            Order.Status.PACKED, EnumSet.of(Order.Status.SHIPPED, Order.Status.CANCELLED),
            Order.Status.SHIPPED, EnumSet.of(Order.Status.DELIVERED, Order.Status.RETURNED),
            Order.Status.DELIVERED, EnumSet.of(Order.Status.RETURNED),
            Order.Status.CANCELLED, EnumSet.noneOf(Order.Status.class),
            Order.Status.RETURNED, EnumSet.noneOf(Order.Status.class));

    private final OrderRepository orderRepository;
    private final OrderItemRepository itemRepository;
    private final OrderPaymentRepository paymentRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderInvoiceRepository invoiceRepository;
    private final CouponRepository couponRepository;
    private final PatientService patientService;
    private final PatientAddressRepository addressRepository;
    private final MedicineService medicineService;
    private final StockService stockService;
    private final PurchaseService purchaseService;
    private final PrescriptionService prescriptionService;
    private final LeadService leadService;
    private final UserRepository userRepository;
    private final DocumentNumberService documentNumberService;
    private final SettingsService settingsService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final ApplicationEventPublisher events;
    private final ControlledDrugRegisterService controlledDrugRegister;

    // ------------------------------------------------------------- preview

    /** Prices, taxes, stock and the Rx verdict before the order is saved. */
    public OrderPreview preview(CreateOrderRequest request) {
        Patient patient = patientService.getEntity(request.patientId());
        boolean interstate = isInterstate(request.addressId());

        List<PreviewLine> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        boolean requiresPrescription = false;
        Map<Long, BigDecimal> medicineSubtotals = new java.util.HashMap<>();

        for (OrderItemRequest item : request.items()) {
            Medicine medicine = medicineService.getEntity(item.medicineId());
            int available = stockService.availableQuantity(medicine.getId());
            BigDecimal unitPrice = item.unitPrice() != null && item.unitPrice().signum() > 0
                    ? item.unitPrice() : medicine.getSalePrice();

            BigDecimal taxable = GstCalculator.taxableValue(BigDecimal.valueOf(item.quantity()),
                    unitPrice, item.discountPercent(), BigDecimal.ZERO);
            GstCalculator.TaxSplit split = GstCalculator.split(taxable, medicine.getGstRate(), interstate);

            subtotal = subtotal.add(taxable);
            medicineSubtotals.merge(medicine.getId(), taxable, BigDecimal::add);
            tax = tax.add(split.totalTax());
            requiresPrescription = requiresPrescription || medicine.requiresPrescription();

            String warning = available < item.quantity()
                    ? "Only " + available + " unit(s) in stock"
                    : medicine.isColdChain() ? "Cold chain item" : null;

            lines.add(new PreviewLine(medicine.getId(), medicine.getBrandName(), item.quantity(),
                    available, unitPrice, medicine.getGstRate(), split.lineTotal(),
                    medicine.requiresPrescription(), available >= item.quantity(), warning));
        }

        RxCheckResult rxCheck = prescriptionService.checkRxGate(patient.getId(),
                request.prescriptionId(), request.items().stream().map(OrderItemRequest::medicineId).toList());

        BigDecimal discount = MoneyUtil.nullSafe(request.discount());
        BigDecimal couponDiscount = resolveCoupon(request.couponCode(), subtotal, medicineSubtotals,
                patient.getId(), parseOrderType(request.orderType()), 0L, false)
                .map(applied -> applied.discount())
                .orElse(BigDecimal.ZERO);
        BigDecimal deliveryFee = resolveDeliveryFee(request.deliveryFee(), subtotal);

        BigDecimal beforeRounding = subtotal.add(tax).add(deliveryFee)
                .subtract(discount).subtract(couponDiscount);
        BigDecimal roundOff = MoneyUtil.roundOff(beforeRounding);

        return new OrderPreview(MoneyUtil.scale(subtotal), MoneyUtil.scale(discount),
                MoneyUtil.scale(couponDiscount), MoneyUtil.scale(tax), MoneyUtil.scale(deliveryFee),
                roundOff, MoneyUtil.scale(beforeRounding.add(roundOff)), requiresPrescription,
                rxCheck.allowed(), rxCheck.reason(), lines);
    }

    // -------------------------------------------------------------- create

    @Transactional
    public OrderResponse create(CreateOrderRequest request) {
        Patient patient = patientService.getEntity(request.patientId());
        if (!patient.canOrder()) {
            throw new BusinessRuleException("PATIENT_BLOCKED",
                    "Orders cannot be placed for a " + patient.getStatus() + " patient");
        }

        List<Long> medicineIds = request.items().stream().map(OrderItemRequest::medicineId).toList();

        // 1. The Rx gate. This is the backend rule from blueprint 7.8.
        RxCheckResult rxCheck = prescriptionService.checkRxGate(patient.getId(),
                request.prescriptionId(), medicineIds);
        if (!rxCheck.allowed()) {
            throw new BusinessRuleException("PRESCRIPTION_REQUIRED", rxCheck.reason(),
                    Map.of("blockedMedicines", String.join(", ", rxCheck.blockedMedicines())));
        }

        Long warehouseId = request.warehouseId() != null ? request.warehouseId()
                : purchaseService.defaultWarehouse().getId();
        boolean interstate = isInterstate(request.addressId());

        Order order = new Order();
        order.setOrderNo(documentNumberService.next("ORD",
                settingsService.getString("order.prefix", "ORD")));
        order.setPatientId(patient.getId());
        order.setFamilyMemberId(request.familyMemberId());
        order.setAddressId(request.addressId() != null ? request.addressId()
                : patient.getPrimaryAddressId());
        order.setLeadId(request.leadId() != null ? request.leadId() : patient.getLeadId());
        order.setPrescriptionId(rxCheck.prescriptionId());
        order.setWarehouseId(warehouseId);
        order.setBranchId(patient.getBranchId());
        order.setOrderType(parseOrderType(request.orderType()));
        order.setSource(parseSource(request.source()));
        order.setExpectedDeliveryDate(request.expectedDeliveryDate());
        order.setNotes(request.notes());
        order.setAssignedTo(SecurityUtils.currentUserId());
        order.setStatus(Order.Status.CREATED);

        Order saved = orderRepository.save(order);

        // 2. Build the lines, FEFO allocating stock when the order is confirmed.
        List<OrderItem> items = new ArrayList<>();
        boolean requiresPrescription = false;
        boolean coldChain = false;

        for (OrderItemRequest itemRequest : request.items()) {
            Medicine medicine = medicineService.getEntity(itemRequest.medicineId());
            requiresPrescription = requiresPrescription || medicine.requiresPrescription();
            coldChain = coldChain || medicine.isColdChain();

            BigDecimal unitPrice = itemRequest.unitPrice() != null
                    && itemRequest.unitPrice().signum() > 0
                    ? itemRequest.unitPrice() : medicine.getSalePrice();

            if (request.confirmNow()) {
                List<AllocationLine> allocations = stockService.allocateFefo(medicine.getId(),
                        warehouseId, itemRequest.quantity(), "ORDER", saved.getId());
                // One order line per allocated batch, so batch and expiry print on the invoice.
                for (AllocationLine allocation : allocations) {
                    items.add(buildItem(saved, medicine, itemRequest, allocation,
                            allocation.quantity(), unitPrice, interstate));
                }
            } else {
                items.add(buildItem(saved, medicine, itemRequest, null,
                        itemRequest.quantity(), unitPrice, interstate));
            }
        }
        itemRepository.saveAll(items);

        // 3. Totals.
        applyTotals(saved, items, request.discount(), request.couponCode(), request.deliveryFee());
        saved.setRequiresPrescription(requiresPrescription);
        saved.setColdChain(coldChain);
        saved.setStockReserved(request.confirmNow());
        if (requiresPrescription && rxCheck.prescriptionId() != null) {
            saved.setStatus(Order.Status.RX_VERIFIED);
        }
        orderRepository.save(saved);

        historyRepository.save(OrderStatusHistory.of(saved.getId(), null, saved.getStatus().name(),
                SecurityUtils.currentUserId(), "Order created"));

        patientService.recordOrder(patient.getId(), saved.getTotal());
        if (saved.getLeadId() != null) {
            leadService.addActivity(saved.getLeadId(), LeadActivity.ActivityType.ORDER_CREATED,
                    "Order " + saved.getOrderNo() + " created",
                    "Total: INR " + MoneyUtil.formatIndian(saved.getTotal()),
                    "ORDER", saved.getId());
        }

        auditService.record("Order", saved.getId(), AuditLog.Action.CREATE,
                "Created order %s for %s, total INR %s".formatted(saved.getOrderNo(),
                        patient.getName(), MoneyUtil.formatIndian(saved.getTotal())));
        return toResponse(saved);
    }

    private OrderItem buildItem(Order order, Medicine medicine, OrderItemRequest request,
                                AllocationLine allocation, int quantity, BigDecimal unitPrice,
                                boolean interstate) {
        BigDecimal taxable = GstCalculator.taxableValue(BigDecimal.valueOf(quantity), unitPrice,
                request.discountPercent(), BigDecimal.ZERO);
        GstCalculator.TaxSplit split = GstCalculator.split(taxable, medicine.getGstRate(), interstate);

        BigDecimal gross = unitPrice.multiply(BigDecimal.valueOf(quantity));

        OrderItem item = new OrderItem();
        item.setOrderId(order.getId());
        item.setMedicineId(medicine.getId());
        item.setBatchId(allocation == null ? null : allocation.batchId());
        item.setPrescriptionItemId(request.prescriptionItemId());
        item.setMedicineName(medicine.getBrandName()
                + (medicine.getStrength() == null ? "" : " " + medicine.getStrength()));
        item.setBatchNo(allocation == null ? null : allocation.batchNo());
        item.setExpiryDate(allocation == null ? null : allocation.expiryDate());
        item.setHsnCode(medicine.getHsnCode());
        item.setQuantity(quantity);
        item.setUnit(medicine.getPackSize() == null ? "STRIP" : "PACK");
        item.setMrp(allocation == null ? medicine.getMrp() : allocation.mrp());
        item.setUnitPrice(MoneyUtil.scale(unitPrice));
        item.setDiscountPercent(MoneyUtil.nullSafe(request.discountPercent()));
        item.setDiscountAmount(MoneyUtil.scale(gross.subtract(taxable)));
        item.setTaxableAmount(split.taxableValue());
        item.setGstRate(medicine.getGstRate());
        item.setCgstAmount(split.cgst());
        item.setSgstAmount(split.sgst());
        item.setIgstAmount(split.igst());
        item.setLineTotal(split.lineTotal());
        item.setSubstituted(request.substitutedForMedicineId() != null);
        item.setSubstitutedForMedicineId(request.substitutedForMedicineId());
        return item;
    }

    private void applyTotals(Order order, List<OrderItem> items, BigDecimal requestedDiscount,
                             String couponCode, BigDecimal requestedDeliveryFee) {
        BigDecimal subtotal = items.stream()
                .map(OrderItem::getTaxableAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = items.stream()
                .map(OrderItem::totalTax)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal discount = MoneyUtil.nullSafe(requestedDiscount);
        BigDecimal deliveryFee = resolveDeliveryFee(requestedDeliveryFee, subtotal);

        Map<Long, BigDecimal> medicineSubtotals = new java.util.HashMap<>();
        items.forEach(item -> medicineSubtotals.merge(item.getMedicineId(), item.getTaxableAmount(), BigDecimal::add));
        BigDecimal couponDiscount = MoneyUtil.nullSafe(order.getCouponDiscount());
        Optional<AppliedCoupon> coupon = resolveCoupon(couponCode, subtotal, medicineSubtotals,
                order.getPatientId(), order.getOrderType(), order.getId(), true);
        if (coupon.isPresent()) {
            couponDiscount = coupon.get().discount();
            order.setCouponId(coupon.get().coupon().getId());
            Coupon entity = coupon.get().coupon();
            entity.setUsedCount(entity.getUsedCount() + 1);
            couponRepository.save(entity);
        }

        BigDecimal beforeRounding = subtotal.add(tax).add(deliveryFee)
                .subtract(discount).subtract(couponDiscount);
        if (beforeRounding.signum() < 0) {
            throw new BusinessRuleException("DISCOUNT_TOO_HIGH",
                    "The discount is more than the order value");
        }
        BigDecimal roundOff = MoneyUtil.roundOff(beforeRounding);

        order.setSubtotal(MoneyUtil.scale(subtotal));
        order.setTax(MoneyUtil.scale(tax));
        order.setDiscount(MoneyUtil.scale(discount));
        order.setCouponDiscount(MoneyUtil.scale(couponDiscount));
        order.setDeliveryFee(MoneyUtil.scale(deliveryFee));
        order.setRoundOff(roundOff);
        order.setTotal(MoneyUtil.scale(beforeRounding.add(roundOff)));
        order.setDueAmount(order.getTotal().subtract(order.getPaidAmount()));
    }

    private record AppliedCoupon(Coupon coupon, BigDecimal discount) {
    }

    private Optional<AppliedCoupon> resolveCoupon(String code, BigDecimal orderValue,
            Map<Long, BigDecimal> medicineSubtotals, Long patientId, Order.OrderType orderType,
            Long excludedOrderId, boolean redeem) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        Coupon coupon = (redeem ? couponRepository.findForRedemption(code.trim())
                : couponRepository.findByCodeIgnoreCaseAndDeletedAtIsNull(code.trim()))
                .orElseThrow(() -> new BusinessRuleException("COUPON_INVALID",
                        "Coupon " + code + " is not valid"));
        if (!coupon.isUsableOn(LocalDate.now())) {
            throw new BusinessRuleException("COUPON_EXPIRED",
                    "Coupon " + coupon.getCode() + " is not usable today");
        }
        if (coupon.getUsageLimitPerPatient() > 0
                && orderRepository.countCouponRedemptions(patientId, coupon.getId()) >= coupon.getUsageLimitPerPatient()) {
            throw new BusinessRuleException("COUPON_PATIENT_LIMIT", "This patient has reached the coupon usage limit");
        }
        if (orderValue.compareTo(coupon.getMinOrderValue()) < 0) {
            throw new BusinessRuleException("COUPON_MIN_VALUE",
                    "This coupon needs a minimum order of INR "
                            + MoneyUtil.formatIndian(coupon.getMinOrderValue()));
        }
        BigDecimal eligible = switch (coupon.getAppliesTo()) {
            case ALL -> orderValue;
            case REFILL -> orderType == Order.OrderType.REFILL ? orderValue : BigDecimal.ZERO;
            case FIRST_ORDER -> orderRepository.countPriorOrders(patientId, Order.Status.CANCELLED, excludedOrderId) == 0
                    ? orderValue : BigDecimal.ZERO;
            case MEDICINE -> Optional.ofNullable(coupon.getAppliesRefId()).map(medicineSubtotals::get)
                    .orElse(BigDecimal.ZERO);
            case CATEGORY -> medicineSubtotals.entrySet().stream()
                    .filter(entry -> coupon.getAppliesRefId() != null
                            && coupon.getAppliesRefId().equals(medicineService.getEntity(entry.getKey()).getCategoryId()))
                    .map(Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add);
        };
        if (eligible.signum() <= 0) {
            throw new BusinessRuleException("COUPON_NOT_APPLICABLE", "This order does not qualify for the coupon");
        }
        return Optional.of(new AppliedCoupon(coupon, coupon.discountForEligibleSubtotal(eligible)));
    }

    private BigDecimal resolveDeliveryFee(BigDecimal requested, BigDecimal subtotal) {
        if (requested != null) {
            return requested;
        }
        BigDecimal freeAbove = settingsService.getDecimal("delivery.free_above",
                BigDecimal.valueOf(499));
        if (subtotal.compareTo(freeAbove) >= 0) {
            return BigDecimal.ZERO;
        }
        return settingsService.getDecimal("delivery.default_fee", BigDecimal.valueOf(40));
    }

    // ------------------------------------------------------ status changes

    @Transactional
    public OrderResponse updateStatus(Long id, UpdateStatusRequest request) {
        Order order = requireOrder(id);
        Order.Status target = parseStatus(request.status());
        Order.Status current = order.getStatus();

        if (current == target) {
            return toResponse(order);
        }
        EnumSet<Order.Status> allowed = ALLOWED_MOVES.getOrDefault(current,
                EnumSet.noneOf(Order.Status.class));
        if (!allowed.contains(target)) {
            throw new BusinessRuleException("INVALID_STATUS_MOVE",
                    "An order cannot go from %s to %s".formatted(current, target));
        }

        switch (target) {
            case PACKED -> ensureStockReserved(order);
            case SHIPPED -> deductStock(order);
            case DELIVERED -> {
                order.setDeliveredAt(Instant.now());
                if (order.getPaymentStatus() == Order.PaymentStatus.COD
                        && order.getDueAmount().signum() > 0) {
                    log.info("Order {} delivered with COD due of {}", order.getOrderNo(),
                            order.getDueAmount());
                }
            }
            case CANCELLED -> releaseStock(order, "Order cancelled");
            default -> { /* RX_PENDING, RX_VERIFIED and RETURNED need no stock action here */ }
        }

        order.setStatus(target);
        Order saved = orderRepository.save(order);

        historyRepository.save(OrderStatusHistory.of(id, current.name(), target.name(),
                SecurityUtils.currentUserId(), request.note()));

        notifyStatusChange(saved, target);
        if (target == Order.Status.DELIVERED) {
            events.publishEvent(new OrderDeliveredEvent(saved.getId(), saved.getPatientId(),
                    saved.getDeliveredAt().atZone(java.time.ZoneId.systemDefault()).toLocalDate()));
        }
        auditService.record("Order", id, AuditLog.Action.STATUS_CHANGE,
                "%s -> %s%s".formatted(current, target,
                        request.note() == null ? "" : ": " + request.note()));
        return toResponse(saved);
    }

    /** Reserves stock for a draft order that was created without confirming. */
    @Transactional
    public OrderResponse confirm(Long id) {
        Order order = requireOrder(id);
        if (order.isStockReserved()) {
            return toResponse(order);
        }
        List<OrderItem> items = items(id);
        List<OrderItem> replacements = new ArrayList<>();

        for (OrderItem item : items) {
            List<AllocationLine> allocations = stockService.allocateFefo(item.getMedicineId(),
                    order.getWarehouseId(), item.getQuantity(), "ORDER", order.getId());

            if (allocations.size() == 1) {
                AllocationLine allocation = allocations.get(0);
                item.setBatchId(allocation.batchId());
                item.setBatchNo(allocation.batchNo());
                item.setExpiryDate(allocation.expiryDate());
                replacements.add(item);
            } else {
                // Split across batches: rewrite the line as one line per batch.
                Medicine medicine = medicineService.getEntity(item.getMedicineId());
                boolean interstate = isInterstate(order.getAddressId());
                for (AllocationLine allocation : allocations) {
                    OrderItemRequest synthetic = new OrderItemRequest(item.getMedicineId(),
                            allocation.quantity(), item.getUnitPrice(), item.getDiscountPercent(),
                            item.getPrescriptionItemId(), item.getSubstitutedForMedicineId());
                    replacements.add(buildItem(order, medicine, synthetic, allocation,
                            allocation.quantity(), item.getUnitPrice(), interstate));
                }
                item.softDelete();
                itemRepository.save(item);
            }
        }
        itemRepository.saveAll(replacements);

        order.setStockReserved(true);
        applyTotals(order, items(id), order.getDiscount(), null, order.getDeliveryFee());
        Order saved = orderRepository.save(order);

        historyRepository.save(OrderStatusHistory.of(id, order.getStatus().name(),
                order.getStatus().name(), SecurityUtils.currentUserId(),
                "Stock reserved on confirmation"));
        return toResponse(saved);
    }

    @Transactional
    public OrderResponse cancel(Long id, CancelOrderRequest request) {
        Order order = requireOrder(id);
        if (!order.isCancellable()) {
            throw new BusinessRuleException("ORDER_NOT_CANCELLABLE",
                    "A " + order.getStatus() + " order cannot be cancelled");
        }
        if (order.isStockDeducted()) {
            throw new BusinessRuleException("ORDER_DISPATCHED",
                    "This order has already been dispatched. Raise a return instead.");
        }

        releaseStock(order, "Order cancelled: " + request.reason());

        Order.Status previous = order.getStatus();
        order.setStatus(Order.Status.CANCELLED);
        order.setCancelReason(request.reason());
        order.setCancelledAt(Instant.now());
        order.setCancelledBy(SecurityUtils.currentUserId());
        if (order.getPaidAmount().signum() == 0) {
            order.setPaymentStatus(Order.PaymentStatus.CANCELLED);
        }
        Order saved = orderRepository.save(order);

        historyRepository.save(OrderStatusHistory.of(id, previous.name(),
                Order.Status.CANCELLED.name(), SecurityUtils.currentUserId(), request.reason()));

        invoiceRepository.findLiveForOrder(id).ifPresent(invoice ->
                log.warn("Order {} cancelled while invoice {} is still issued; raise a credit note",
                        order.getOrderNo(), invoice.getInvoiceNo()));

        auditService.record("Order", id, AuditLog.Action.CANCEL, request.reason());
        return toResponse(saved);
    }

    private void ensureStockReserved(Order order) {
        if (!order.isStockReserved()) {
            throw new BusinessRuleException("STOCK_NOT_RESERVED",
                    "Confirm the order first so stock is reserved");
        }
    }

    private void deductStock(Order order) {
        if (order.isStockDeducted()) {
            return;
        }
        ensureStockReserved(order);
        List<OrderItem> dispatchItems = items(order.getId());
        for (OrderItem item : dispatchItems) {
            if (item.getBatchId() == null) {
                throw new BusinessRuleException("BATCH_MISSING",
                        item.getMedicineName() + " has no batch allocated");
            }
            stockService.deduct(item.getBatchId(), item.getQuantity(), "ORDER", order.getId(),
                    "Dispatched with order " + order.getOrderNo());
        }
        controlledDrugRegister.recordDispatch(order, dispatchItems);
        order.setStockDeducted(true);
    }

    private void releaseStock(Order order, String reason) {
        if (!order.isStockReserved() || order.isStockDeducted()) {
            return;
        }
        for (OrderItem item : items(order.getId())) {
            if (item.getBatchId() != null) {
                stockService.releaseReservation(item.getBatchId(), item.getQuantity(),
                        "ORDER", order.getId());
            }
        }
        order.setStockReserved(false);
        log.debug("Released reservations for order {}: {}", order.getOrderNo(), reason);
    }

    // ------------------------------------------------------------ payments

    @Transactional
    public PaymentResponse recordPayment(Long orderId, PaymentRequest request) {
        Order order = requireOrder(orderId);
        if (order.getStatus() == Order.Status.CANCELLED) {
            throw new BusinessRuleException("ORDER_CANCELLED",
                    "A payment cannot be recorded against a cancelled order");
        }

        BigDecimal alreadyPaid = paymentRepository.totalReceived(orderId);
        BigDecimal remaining = order.getTotal().subtract(alreadyPaid);
        if (request.amount().compareTo(remaining) > 0) {
            throw new BusinessRuleException("OVERPAYMENT",
                    "Only INR %s is outstanding on this order"
                            .formatted(MoneyUtil.formatIndian(remaining)));
        }

        OrderPayment payment = new OrderPayment();
        payment.setOrderId(orderId);
        payment.setPaymentNo(documentNumberService.next("PAY", "PAY"));
        payment.setAmount(MoneyUtil.scale(request.amount()));
        payment.setMode(parsePaymentMode(request.mode()));
        payment.setReferenceNo(request.referenceNo());
        payment.setPaidAt(request.paidAt() == null ? Instant.now() : request.paidAt());
        payment.setReceivedBy(SecurityUtils.currentUserId());
        payment.setCollectedByAgentId(request.collectedByAgentId());
        payment.setNotes(request.notes());
        OrderPayment saved = paymentRepository.save(payment);

        refreshPaymentStatus(order);
        orderRepository.save(order);

        auditService.record("OrderPayment", saved.getId(), AuditLog.Action.CREATE,
                "Recorded INR %s by %s against order %s".formatted(
                        MoneyUtil.formatIndian(saved.getAmount()), saved.getMode(),
                        order.getOrderNo()));
        return toPaymentResponse(saved);
    }

    /** Recomputes paid, due and payment status from the recorded payments. */
    @Transactional
    public void refreshPaymentStatus(Order order) {
        BigDecimal paid = paymentRepository.totalReceived(order.getId());
        order.setPaidAmount(MoneyUtil.scale(paid));
        order.setDueAmount(MoneyUtil.scale(order.getTotal().subtract(paid)));

        if (paid.signum() == 0) {
            boolean cod = paymentRepository.findByOrderIdAndDeletedAtIsNullOrderByPaidAtDesc(
                            order.getId()).stream()
                    .anyMatch(payment -> payment.getMode() == OrderPayment.Mode.COD);
            order.setPaymentStatus(cod ? Order.PaymentStatus.COD : Order.PaymentStatus.PENDING);
        } else if (order.getDueAmount().signum() <= 0) {
            order.setPaymentStatus(Order.PaymentStatus.PAID);
        } else {
            order.setPaymentStatus(Order.PaymentStatus.PARTIAL);
        }
    }

    public List<PaymentResponse> payments(Long orderId) {
        requireOrder(orderId);
        return paymentRepository.findByOrderIdAndDeletedAtIsNullOrderByPaidAtDesc(orderId).stream()
                .map(this::toPaymentResponse)
                .toList();
    }

    // ------------------------------------------------------------- queries

    public Page<OrderListItem> search(String query, Long patientId, Order.Status status,
                                      Order.PaymentStatus paymentStatus, Instant from, Instant to,
                                      Pageable pageable) {
        Specification<Order> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (query != null && !query.isBlank()) {
                predicates.add(builder.like(builder.lower(root.get("orderNo")),
                        "%" + query.trim().toLowerCase() + "%"));
            }
            if (patientId != null) {
                predicates.add(builder.equal(root.get("patientId"), patientId));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (paymentStatus != null) {
                predicates.add(builder.equal(root.get("paymentStatus"), paymentStatus));
            }
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return orderRepository.findAll(specification, pageable).map(this::toListItem);
    }

    public OrderResponse get(Long id) {
        return toResponse(requireOrder(id));
    }

    public Page<OrderListItem> forPatient(Long patientId, Pageable pageable) {
        patientService.getAccessibleEntity(patientId);
        return orderRepository.findByPatientIdAndDeletedAtIsNullOrderByCreatedAtDesc(patientId, pageable)
                .map(this::toListItem);
    }

    public List<OrderStatusHistoryItem> history(Long orderId) {
        requireOrder(orderId);
        return historyRepository.findByOrderIdAndDeletedAtIsNullOrderByChangedAtDesc(orderId).stream()
                .map(entry -> new OrderStatusHistoryItem(entry.getId(), entry.getFromStatus(),
                        entry.getToStatus(), entry.getChangedBy(), userName(entry.getChangedBy()),
                        entry.getChangedAt(), entry.getNote()))
                .toList();
    }

    public Page<OrderListItem> pendingPayments(Pageable pageable) {
        return orderRepository.findPendingPayments(
                        List.of(Order.PaymentStatus.PENDING, Order.PaymentStatus.PARTIAL,
                                Order.PaymentStatus.COD), pageable)
                .map(this::toListItem);
    }

    /** Recall support: every order that contains a given batch. */
    public List<OrderListItem> ordersWithBatch(Long batchId) {
        return orderRepository.findByBatch(batchId).stream().map(this::toListItem).toList();
    }

    public Order requireOrder(Long id) {
        return orderRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Order", id));
    }

    public List<OrderItem> items(Long orderId) {
        return itemRepository.findByOrderIdAndDeletedAtIsNull(orderId);
    }

    // ------------------------------------------------------------- helpers

    private boolean isInterstate(Long addressId) {
        String sellerStateCode = settingsService.getString("gst.place_of_supply_code", "27");
        if (addressId == null) {
            return false;
        }
        return addressRepository.findByIdAndDeletedAtIsNull(addressId)
                .map(address -> GstCalculator.isInterState(sellerStateCode, address.getStateCode()))
                .orElse(false);
    }

    private void notifyStatusChange(Order order, Order.Status status) {
        if (order.getAssignedTo() == null
                || order.getAssignedTo().equals(SecurityUtils.currentUserId())) {
            return;
        }
        notificationService.notify(order.getAssignedTo(), Notification.Type.ORDER_STATUS,
                "Order " + order.getOrderNo() + " is now " + status.name().toLowerCase(),
                null, "ORDER", order.getId(), "/orders/" + order.getId());
    }

    private OrderListItem toListItem(Order order) {
        Patient patient = patientService.getEntity(order.getPatientId());
        return new OrderListItem(order.getId(), order.getOrderNo(), order.getPatientId(),
                patient.getName(), patient.getPhone(), order.getStatus().name(),
                order.getPaymentStatus().name(), order.getTotal(), order.getDueAmount(),
                order.isColdChain(), order.isRequiresPrescription(),
                order.getExpectedDeliveryDate(), order.getCreatedAt(),
                userName(order.getCreatedBy()));
    }

    public OrderResponse toResponse(Order order) {
        Patient patient = patientService.getEntity(order.getPatientId());
        String address = order.getAddressId() == null ? null
                : addressRepository.findByIdAndDeletedAtIsNull(order.getAddressId())
                        .map(PatientAddress::formatted).orElse(null);
        Optional<OrderInvoice> invoice = invoiceRepository.findLiveForOrder(order.getId());
        String prescriptionNo = order.getPrescriptionId() == null ? null
                : prescriptionService.requirePrescription(order.getPrescriptionId())
                        .getPrescriptionNo();

        List<OrderItemResponse> items = items(order.getId()).stream()
                .map(item -> new OrderItemResponse(item.getId(), item.getMedicineId(),
                        item.getMedicineName(), item.getBatchId(), item.getBatchNo(),
                        item.getExpiryDate(), item.getHsnCode(), item.getQuantity(), item.getUnit(),
                        item.getMrp(), item.getUnitPrice(), item.getDiscountPercent(),
                        item.getDiscountAmount(), item.getTaxableAmount(), item.getGstRate(),
                        item.getCgstAmount(), item.getSgstAmount(), item.getIgstAmount(),
                        item.getLineTotal(), item.isSubstituted(), item.getReturnedQuantity()))
                .toList();

        return new OrderResponse(order.getId(), order.getOrderNo(), order.getPatientId(),
                patient.getName(), patient.getPhone(), order.getFamilyMemberId(),
                order.getAddressId(), address, order.getLeadId(), order.getPrescriptionId(),
                prescriptionNo, order.getWarehouseId(), order.getOrderType().name(),
                order.getSource().name(), order.getStatus().name(), order.isRequiresPrescription(),
                order.getSubtotal(), order.getDiscount(), order.getCouponId(),
                order.getCouponDiscount(), order.getTax(), order.getDeliveryFee(),
                order.getRoundOff(), order.getTotal(), order.getPaidAmount(), order.getDueAmount(),
                order.getPaymentStatus().name(), order.isColdChain(),
                order.getExpectedDeliveryDate(), order.getNotes(), order.isStockReserved(),
                order.isStockDeducted(), invoice.map(OrderInvoice::getId).orElse(null),
                invoice.map(OrderInvoice::getInvoiceNo).orElse(null), items,
                order.getCreatedAt(), order.getCreatedBy(), userName(order.getCreatedBy()));
    }

    private PaymentResponse toPaymentResponse(OrderPayment payment) {
        return new PaymentResponse(payment.getId(), payment.getOrderId(), payment.getPaymentNo(),
                payment.getAmount(), payment.getMode().name(), payment.getReferenceNo(),
                payment.getPaidAt(), payment.getReceivedBy(), userName(payment.getReceivedBy()),
                payment.getStatus().name(), payment.getNotes());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private Order.Status parseStatus(String raw) {
        try {
            return Order.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_STATUS",
                    "Status must be CREATED, RX_PENDING, RX_VERIFIED, PACKED, SHIPPED, "
                            + "DELIVERED, CANCELLED or RETURNED");
        }
    }

    private Order.OrderType parseOrderType(String raw) {
        if (raw == null || raw.isBlank()) {
            return Order.OrderType.NEW;
        }
        try {
            return Order.OrderType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return Order.OrderType.NEW;
        }
    }

    private Order.Source parseSource(String raw) {
        if (raw == null || raw.isBlank()) {
            return Order.Source.TELECALL;
        }
        try {
            return Order.Source.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return Order.Source.TELECALL;
        }
    }

    private OrderPayment.Mode parsePaymentMode(String raw) {
        try {
            return OrderPayment.Mode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_PAYMENT_MODE",
                    "Mode must be CASH, UPI, CARD, COD, BANK_TRANSFER, CHEQUE, WALLET "
                            + "or CREDIT_NOTE");
        }
    }
}
