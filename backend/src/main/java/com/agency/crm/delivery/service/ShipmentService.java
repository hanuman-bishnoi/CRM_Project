package com.agency.crm.delivery.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.delivery.dto.DeliveryDtos.CreateShipmentRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.DeliveryDashboard;
import com.agency.crm.delivery.dto.DeliveryDtos.ProofRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.ProofResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.ShipmentBoard;
import com.agency.crm.delivery.dto.DeliveryDtos.ShipmentResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.ShipmentStatusRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.StatusHistoryItem;
import com.agency.crm.delivery.dto.DeliveryDtos.UpdateShipmentRequest;
import com.agency.crm.delivery.entity.DeliveryAgent;
import com.agency.crm.delivery.entity.DeliveryProof;
import com.agency.crm.delivery.entity.ReturnPickup;
import com.agency.crm.delivery.entity.Shipment;
import com.agency.crm.delivery.entity.ShipmentStatusHistory;
import com.agency.crm.delivery.repository.DeliveryAgentRepository;
import com.agency.crm.delivery.repository.DeliveryProofRepository;
import com.agency.crm.delivery.repository.ReturnPickupRepository;
import com.agency.crm.delivery.repository.ShipmentRepository;
import com.agency.crm.delivery.repository.ShipmentStatusHistoryRepository;
import com.agency.crm.order.dto.OrderDtos.PaymentRequest;
import com.agency.crm.order.dto.OrderDtos.UpdateStatusRequest;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.service.OrderService;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.entity.PatientAddress;
import com.agency.crm.patient.repository.PatientAddressRepository;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import com.agency.crm.system.service.FileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shipments with manual status updates (blueprint module 15).
 *
 * <p>V1 has no courier API and no live tracking. Staff move the status by hand
 * and every move is stored with who did it and when. A shipment drives its order
 * forward: dispatch ships the order (which deducts stock), delivery closes it,
 * and cash on delivery is recorded as a payment.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class ShipmentService {

    /** A shipment gets this many delivery attempts before it must be returned. */
    private static final int MAX_ATTEMPTS = 3;

    private static final Map<Shipment.Status, EnumSet<Shipment.Status>> ALLOWED = new EnumMap<>(Map.of(
            Shipment.Status.PACKED, EnumSet.of(Shipment.Status.DISPATCHED, Shipment.Status.CANCELLED),
            Shipment.Status.DISPATCHED, EnumSet.of(Shipment.Status.OUT_FOR_DELIVERY,
                    Shipment.Status.DELIVERED, Shipment.Status.FAILED, Shipment.Status.RETURNED),
            Shipment.Status.OUT_FOR_DELIVERY, EnumSet.of(Shipment.Status.DELIVERED,
                    Shipment.Status.FAILED),
            Shipment.Status.FAILED, EnumSet.of(Shipment.Status.OUT_FOR_DELIVERY,
                    Shipment.Status.DISPATCHED, Shipment.Status.RETURNED),
            Shipment.Status.DELIVERED, EnumSet.noneOf(Shipment.Status.class),
            Shipment.Status.RETURNED, EnumSet.noneOf(Shipment.Status.class),
            Shipment.Status.CANCELLED, EnumSet.noneOf(Shipment.Status.class)));

    private final ShipmentRepository shipmentRepository;
    private final ShipmentStatusHistoryRepository historyRepository;
    private final DeliveryProofRepository proofRepository;
    private final DeliveryAgentRepository agentRepository;
    private final ReturnPickupRepository returnPickupRepository;
    private final OrderService orderService;
    private final PatientService patientService;
    private final PatientAddressRepository addressRepository;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final DocumentNumberService documentNumberService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    // --------------------------------------------------------------- create

    @Transactional
    public ShipmentResponse create(Long orderId, CreateShipmentRequest request) {
        Order order = orderService.requireOrder(orderId);

        if (order.getStatus() != Order.Status.PACKED) {
            throw new BusinessRuleException("ORDER_NOT_PACKED",
                    "Pack the order first. It is " + order.getStatus() + " right now.");
        }
        boolean hasLive = shipmentRepository.findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(orderId)
                .stream().anyMatch(Shipment::isActive);
        if (hasLive) {
            throw new BusinessRuleException("SHIPMENT_EXISTS",
                    "This order already has a shipment in progress");
        }

        DeliveryAgent agent = request.agentId() == null ? null : requireAgent(request.agentId());
        if (agent != null && !agent.isActive()) {
            throw new BusinessRuleException("AGENT_INACTIVE", agent.getName() + " is not active");
        }

        Patient patient = patientService.getEntity(order.getPatientId());
        PatientAddress address = order.getAddressId() == null ? null
                : addressRepository.findByIdAndDeletedAtIsNull(order.getAddressId()).orElse(null);

        Shipment shipment = new Shipment();
        shipment.setShipmentNo(documentNumberService.next("SHP", "SHP"));
        shipment.setOrderId(orderId);
        shipment.setAgentId(request.agentId());
        shipment.setCourierName(request.courierName());
        shipment.setTrackingNumber(request.trackingNumber());
        shipment.setDeliveryType(request.deliveryType() == null || request.deliveryType().isBlank()
                ? Shipment.DeliveryType.STANDARD
                : Shipment.DeliveryType.valueOf(request.deliveryType().trim().toUpperCase()));
        shipment.setColdChain(order.isColdChain());
        shipment.setDeliveryNotes(request.deliveryNotes());
        shipment.setPackedAt(Instant.now());
        shipment.setPackedBy(SecurityUtils.currentUserId());
        shipment.setRecipientName(address != null && address.getContactName() != null
                ? address.getContactName() : patient.getName());
        shipment.setRecipientPhone(address != null && address.getContactPhone() != null
                ? address.getContactPhone() : patient.getPhone());
        shipment.setDeliveryAddress(address == null ? null : address.formatted());
        shipment.setPincode(address == null ? null : address.getPincode());

        // COD: the unpaid balance is what the agent must collect.
        boolean cod = order.getPaymentStatus() == Order.PaymentStatus.COD
                || order.getPaymentStatus() == Order.PaymentStatus.PENDING;
        shipment.setCodAmount(cod ? order.getDueAmount() : BigDecimal.ZERO);

        if (shipment.getCodAmount().signum() > 0 && agent != null) {
            if (!agent.isCanCollectCod()) {
                throw new BusinessRuleException("AGENT_NO_COD",
                        agent.getName() + " is not allowed to collect cash on delivery");
            }
            if (agent.getCodLimit() != null && agent.getCodLimit().signum() > 0
                    && shipment.getCodAmount().compareTo(agent.getCodLimit()) > 0) {
                throw new BusinessRuleException("COD_LIMIT_EXCEEDED",
                        agent.getName() + " can carry at most INR " + agent.getCodLimit());
            }
        }

        Shipment saved = shipmentRepository.save(shipment);
        historyRepository.save(ShipmentStatusHistory.of(saved.getId(), null,
                Shipment.Status.PACKED.name(), SecurityUtils.currentUserId(), null, "Shipment created"));

        auditService.record("Shipment", saved.getId(), AuditLog.Action.CREATE,
                "Created shipment " + saved.getShipmentNo() + " for order " + order.getOrderNo());
        return toResponse(saved);
    }

    @Transactional
    public ShipmentResponse update(Long id, UpdateShipmentRequest request) {
        Shipment shipment = requireShipment(id);
        if (!shipment.isActive()) {
            throw new BusinessRuleException("SHIPMENT_CLOSED", "A closed shipment cannot be edited");
        }
        if (request.agentId() != null) {
            DeliveryAgent agent = requireAgent(request.agentId());
            if (!agent.isActive()) {
                throw new BusinessRuleException("AGENT_INACTIVE", agent.getName() + " is not active");
            }
            shipment.setAgentId(request.agentId());
        }
        shipment.setCourierName(request.courierName());
        shipment.setTrackingNumber(request.trackingNumber());
        shipment.setDeliveryNotes(request.deliveryNotes());
        return toResponse(shipmentRepository.save(shipment));
    }

    // --------------------------------------------------------------- status

    @Transactional
    public ShipmentResponse updateStatus(Long id, ShipmentStatusRequest request) {
        Shipment shipment = requireShipment(id);
        Shipment.Status target = parseStatus(request.status());
        Shipment.Status current = shipment.getStatus();

        if (current == target) {
            return toResponse(shipment);
        }
        if (!ALLOWED.getOrDefault(current, EnumSet.noneOf(Shipment.Status.class)).contains(target)) {
            throw new BusinessRuleException("INVALID_STATUS_MOVE",
                    "A shipment cannot go from %s to %s".formatted(current, target));
        }

        Order order = orderService.requireOrder(shipment.getOrderId());
        Instant now = Instant.now();

        // Checked before the attempt counter moves, so the last allowed attempt still works.
        if (current == Shipment.Status.FAILED && target == Shipment.Status.OUT_FOR_DELIVERY
                && shipment.getAttemptCount() >= MAX_ATTEMPTS) {
            throw new BusinessRuleException("MAX_ATTEMPTS",
                    "This shipment has used all " + MAX_ATTEMPTS
                            + " delivery attempts. Return it to the warehouse.");
        }

        switch (target) {
            case DISPATCHED -> {
                if (shipment.getAgentId() == null && blank(shipment.getCourierName())) {
                    throw new BusinessRuleException("AGENT_REQUIRED",
                            "Assign a delivery agent or enter a courier name before dispatch");
                }
                shipment.setDispatchedAt(now);
                if (order.getStatus() == Order.Status.PACKED) {
                    // Shipping the order is what deducts stock.
                    orderService.updateStatus(order.getId(), new UpdateStatusRequest("SHIPPED",
                            "Dispatched with shipment " + shipment.getShipmentNo()));
                }
            }
            case OUT_FOR_DELIVERY -> {
                shipment.setOutForDeliveryAt(now);
                shipment.setAttemptCount(shipment.getAttemptCount() + 1);
            }
            case DELIVERED -> {
                shipment.setDeliveredAt(now);
                if (shipment.getAttemptCount() == 0) {
                    shipment.setAttemptCount(1);
                }
                settleCod(shipment, order, request.codCollected());
                if (order.getStatus() == Order.Status.SHIPPED) {
                    orderService.updateStatus(order.getId(), new UpdateStatusRequest("DELIVERED",
                            "Delivered via shipment " + shipment.getShipmentNo()));
                }
            }
            case FAILED -> {
                if (request.failureCode() == null || request.failureCode().isBlank()) {
                    throw new BusinessRuleException("FAILURE_REASON_REQUIRED",
                            "Pick a failure reason for the delivery attempt");
                }
                shipment.setFailureCode(Shipment.FailureCode.valueOf(
                        request.failureCode().trim().toUpperCase()));
                shipment.setFailureReason(request.failureReason());
                shipment.setNextAttemptDate(request.nextAttemptDate());
                if (shipment.getAttemptCount() == 0) {
                    shipment.setAttemptCount(1);
                }
            }
            case RETURNED -> {
                if (order.getStatus() == Order.Status.SHIPPED) {
                    orderService.updateStatus(order.getId(), new UpdateStatusRequest("RETURNED",
                            "Shipment " + shipment.getShipmentNo() + " returned to warehouse"));
                }
            }
            default -> { /* CANCELLED needs no order change: the order stays PACKED */ }
        }

        shipment.setStatus(target);
        if (target != Shipment.Status.FAILED) {
            shipment.setFailureCode(null);
            shipment.setFailureReason(null);
        }
        Shipment saved = shipmentRepository.save(shipment);

        historyRepository.save(ShipmentStatusHistory.of(id, current.name(), target.name(),
                SecurityUtils.currentUserId(), request.locationNote(), request.note()));

        notifyOwner(order, saved, target);
        auditService.record("Shipment", id, AuditLog.Action.STATUS_CHANGE,
                "%s -> %s".formatted(current, target));
        return toResponse(saved);
    }

    /** COD: records the cash the agent handed over against the order. */
    private void settleCod(Shipment shipment, Order order, BigDecimal collected) {
        if (shipment.getCodAmount().signum() <= 0) {
            return;
        }
        BigDecimal amount = collected == null ? shipment.getCodAmount() : collected;
        if (amount.compareTo(shipment.getCodAmount()) > 0) {
            throw new BusinessRuleException("COD_OVER_COLLECTED",
                    "More cash was collected than the INR " + shipment.getCodAmount() + " due");
        }
        shipment.setCodCollected(amount);

        if (amount.signum() > 0) {
            orderService.recordPayment(order.getId(), new PaymentRequest(amount, "COD",
                    shipment.getShipmentNo(), null, shipment.getAgentId(),
                    "Collected on delivery"));
        }
    }

    private void notifyOwner(Order order, Shipment shipment, Shipment.Status status) {
        if (order.getAssignedTo() == null || order.getAssignedTo().equals(SecurityUtils.currentUserId())) {
            return;
        }
        notificationService.notify(order.getAssignedTo(), Notification.Type.SHIPMENT_UPDATE,
                "Shipment " + shipment.getShipmentNo() + ": " + status.name().replace('_', ' ').toLowerCase(),
                "Order " + order.getOrderNo(), "SHIPMENT", shipment.getId(),
                "/shipments/" + shipment.getId(),
                status == Shipment.Status.FAILED ? Notification.Severity.WARNING
                        : status == Shipment.Status.DELIVERED ? Notification.Severity.SUCCESS
                        : Notification.Severity.INFO);
    }

    // ---------------------------------------------------------------- proof

    @Transactional
    public ProofResponse addProof(Long shipmentId, ProofRequest request, MultipartFile file) {
        Shipment shipment = requireShipment(shipmentId);

        DeliveryProof proof = new DeliveryProof();
        proof.setShipmentId(shipmentId);
        proof.setProofType(DeliveryProof.ProofType.valueOf(request.proofType().trim().toUpperCase()));
        proof.setReceivedByName(request.receivedByName());
        proof.setRelation(request.relation());
        proof.setLatitude(request.latitude());
        proof.setLongitude(request.longitude());
        proof.setNotes(request.notes());
        proof.setCapturedBy(SecurityUtils.currentUserId());

        if (file != null && !file.isEmpty()) {
            FileUpload stored = fileService.upload(file, FileUpload.Category.PROOF,
                    "SHIPMENT", shipment.getId());
            proof.setFileId(stored.getId());
        } else if (request.signatureData() != null && !request.signatureData().isBlank()) {
            proof.setSignatureData(request.signatureData());
        } else if (proof.getProofType() == DeliveryProof.ProofType.PHOTO
                || proof.getProofType() == DeliveryProof.ProofType.SIGNATURE) {
            throw new BusinessRuleException("PROOF_CONTENT_REQUIRED",
                    "Attach a photo or a signature for this proof");
        }
        return toProofResponse(proofRepository.save(proof));
    }

    public List<ProofResponse> proofs(Long shipmentId) {
        requireShipment(shipmentId);
        return proofRepository.findByShipmentIdAndDeletedAtIsNullOrderByCapturedAtDesc(shipmentId)
                .stream().map(this::toProofResponse).toList();
    }

    // -------------------------------------------------------------- queries

    public ShipmentResponse get(Long id) {
        return toResponse(requireShipment(id));
    }

    public List<ShipmentResponse> forOrder(Long orderId) {
        orderService.requireOrder(orderId);
        return shipmentRepository.findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(orderId).stream()
                .map(this::toResponse).toList();
    }

    public Page<ShipmentResponse> search(Shipment.Status status, Long agentId, Pageable pageable) {
        return shipmentRepository.search(status, agentId, pageable).map(this::toResponse);
    }

    public ShipmentBoard board() {
        Pageable page = PageRequest.of(0, 100);
        return new ShipmentBoard(
                shipmentRepository.search(Shipment.Status.PACKED, null, page).map(this::toResponse).getContent(),
                shipmentRepository.search(Shipment.Status.DISPATCHED, null, page).map(this::toResponse).getContent(),
                shipmentRepository.search(Shipment.Status.OUT_FOR_DELIVERY, null, page).map(this::toResponse).getContent(),
                shipmentRepository.search(Shipment.Status.FAILED, null, page).map(this::toResponse).getContent());
    }

    public List<StatusHistoryItem> history(Long shipmentId) {
        requireShipment(shipmentId);
        return historyRepository.findByShipmentIdAndDeletedAtIsNullOrderByChangedAtDesc(shipmentId)
                .stream()
                .map(entry -> new StatusHistoryItem(entry.getId(), entry.getFromStatus(),
                        entry.getToStatus(), entry.getChangedBy(), userName(entry.getChangedBy()),
                        entry.getChangedAt(), entry.getLocationNote(), entry.getNote()))
                .toList();
    }

    /** Coordinator dashboard: counts by status, failures, returns and COD to collect. */
    public DeliveryDashboard dashboard() {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (Shipment.Status status : Shipment.Status.values()) {
            byStatus.put(status.name(), 0L);
        }
        shipmentRepository.countByStatus()
                .forEach(row -> byStatus.put(((Shipment.Status) row[0]).name(),
                        ((Number) row[1]).longValue()));

        ZoneId zone = ZoneId.systemDefault();
        Instant start = LocalDate.now(zone).atStartOfDay(zone).toInstant();
        Instant end = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();

        BigDecimal codShort = shipmentRepository.findCodShort(Shipment.Status.DELIVERED).stream()
                .map(shipment -> shipment.getCodAmount().subtract(shipment.getCodCollected()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new DeliveryDashboard(byStatus,
                byStatus.getOrDefault(Shipment.Status.FAILED.name(), 0L),
                returnPickupRepository.countByStatusAndDeletedAtIsNull(ReturnPickup.Status.REQUESTED)
                        + returnPickupRepository.countByStatusAndDeletedAtIsNull(ReturnPickup.Status.SCHEDULED),
                shipmentRepository.countDeliveredBetween(start, end, Shipment.Status.DELIVERED),
                byStatus.getOrDefault(Shipment.Status.OUT_FOR_DELIVERY.name(), 0L), codShort);
    }

    // -------------------------------------------------------------- helpers

    public Shipment requireShipment(Long id) {
        return shipmentRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Shipment", id));
    }

    private DeliveryAgent requireAgent(Long id) {
        return agentRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Delivery agent", id));
    }

    private ShipmentResponse toResponse(Shipment shipment) {
        Order order = orderService.requireOrder(shipment.getOrderId());
        String agentName = shipment.getAgentId() == null ? null
                : agentRepository.findByIdAndDeletedAtIsNull(shipment.getAgentId())
                        .map(DeliveryAgent::getName).orElse(null);

        return new ShipmentResponse(shipment.getId(), shipment.getShipmentNo(), shipment.getOrderId(),
                order.getOrderNo(), shipment.getAgentId(), agentName, shipment.getCourierName(),
                shipment.getTrackingNumber(), shipment.getDeliveryType().name(),
                shipment.isColdChain(), shipment.getStatus().name(), shipment.getAttemptCount(),
                shipment.getFailureReason(),
                shipment.getFailureCode() == null ? null : shipment.getFailureCode().name(),
                shipment.getNextAttemptDate(), shipment.getRecipientName(),
                shipment.getRecipientPhone(), shipment.getDeliveryAddress(), shipment.getPincode(),
                shipment.getCodAmount(), shipment.getCodCollected(), shipment.getDeliveryNotes(),
                shipment.getPackedAt(), shipment.getDispatchedAt(), shipment.getOutForDeliveryAt(),
                shipment.getDeliveredAt(), proofRepository.existsByShipmentIdAndDeletedAtIsNull(
                        shipment.getId()), shipment.getCreatedAt());
    }

    private ProofResponse toProofResponse(DeliveryProof proof) {
        return new ProofResponse(proof.getId(), proof.getProofType().name(), proof.getFileId(),
                proof.getSignatureData() != null, proof.getReceivedByName(), proof.getRelation(),
                proof.getCapturedAt(), proof.getCapturedBy(), proof.getNotes());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private Shipment.Status parseStatus(String raw) {
        try {
            return Shipment.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_STATUS",
                    "Status must be PACKED, DISPATCHED, OUT_FOR_DELIVERY, DELIVERED, FAILED, "
                            + "RETURNED or CANCELLED");
        }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
