package com.agency.crm.delivery.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.delivery.dto.DeliveryDtos.AgentRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.AgentResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.ReturnInspectionRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.ReturnPickupRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.ReturnPickupResponse;
import com.agency.crm.delivery.entity.DeliveryAgent;
import com.agency.crm.delivery.entity.ReturnPickup;
import com.agency.crm.delivery.entity.Shipment;
import com.agency.crm.delivery.repository.DeliveryAgentRepository;
import com.agency.crm.delivery.repository.ReturnPickupRepository;
import com.agency.crm.delivery.repository.ShipmentRepository;
import com.agency.crm.inventory.service.StockService;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.entity.OrderItem;
import com.agency.crm.order.service.OrderService;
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
import java.util.List;

/** Delivery agents and return pickups (blueprint module 15). */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class ReturnPickupService {

    private final ReturnPickupRepository pickupRepository;
    private final DeliveryAgentRepository agentRepository;
    private final ShipmentRepository shipmentRepository;
    private final OrderService orderService;
    private final StockService stockService;
    private final UserRepository userRepository;
    private final DocumentNumberService documentNumberService;
    private final AuditService auditService;

    // --------------------------------------------------------------- agents

    public List<AgentResponse> agents(boolean activeOnly) {
        List<DeliveryAgent> agents = activeOnly
                ? agentRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                : agentRepository.findByDeletedAtIsNullOrderByNameAsc();
        return agents.stream().map(this::toAgentResponse).toList();
    }

    @Transactional
    public AgentResponse createAgent(AgentRequest request) {
        DeliveryAgent agent = new DeliveryAgent();
        applyAgent(agent, request);
        DeliveryAgent saved = agentRepository.save(agent);
        auditService.record("DeliveryAgent", saved.getId(), AuditLog.Action.CREATE,
                "Added delivery agent " + saved.getName());
        return toAgentResponse(saved);
    }

    @Transactional
    public AgentResponse updateAgent(Long id, AgentRequest request) {
        DeliveryAgent agent = agentRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Delivery agent", id));
        applyAgent(agent, request);
        return toAgentResponse(agentRepository.save(agent));
    }

    @Transactional
    public void deactivateAgent(Long id) {
        DeliveryAgent agent = agentRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Delivery agent", id));
        agent.setActive(false);
        agentRepository.save(agent);
    }

    private void applyAgent(DeliveryAgent agent, AgentRequest request) {
        agent.setAgentType(request.agentType() == null || request.agentType().isBlank()
                ? DeliveryAgent.AgentType.IN_HOUSE
                : DeliveryAgent.AgentType.valueOf(request.agentType().trim().toUpperCase()));
        agent.setName(request.name().trim());
        agent.setUserId(request.userId());
        agent.setEmployeeId(request.employeeId());
        agent.setCourierCompany(request.courierCompany());
        agent.setPhone(blankToNull(request.phone()));
        agent.setAltPhone(blankToNull(request.altPhone()));
        agent.setVehicleType(request.vehicleType());
        agent.setVehicleNumber(request.vehicleNumber());
        agent.setLicenseNo(request.licenseNo());
        agent.setServiceAreas(request.serviceAreas());
        agent.setBranchId(request.branchId());
        agent.setCanCollectCod(request.canCollectCod());
        agent.setCodLimit(request.codLimit() == null ? BigDecimal.ZERO : request.codLimit());
        agent.setActive(request.active());
    }

    // -------------------------------------------------------------- returns

    @Transactional
    public ReturnPickupResponse request(ReturnPickupRequest request) {
        Order order = orderService.requireOrder(request.orderId());
        if (order.getStatus() != Order.Status.DELIVERED && order.getStatus() != Order.Status.SHIPPED
                && order.getStatus() != Order.Status.RETURNED) {
            throw new BusinessRuleException("ORDER_NOT_DELIVERED",
                    "A return can only be raised for an order that has gone out");
        }

        ReturnPickup pickup = new ReturnPickup();
        pickup.setPickupNo(documentNumberService.next("RET", "RET"));
        pickup.setOrderId(order.getId());
        pickup.setShipmentId(request.shipmentId());
        pickup.setRefundId(request.refundId());
        pickup.setAgentId(request.agentId());
        pickup.setReason(request.reason());
        pickup.setReasonCode(request.reasonCode() == null || request.reasonCode().isBlank()
                ? ReturnPickup.ReasonCode.OTHER
                : ReturnPickup.ReasonCode.valueOf(request.reasonCode().trim().toUpperCase()));
        pickup.setScheduledOn(request.scheduledOn());
        pickup.setStatus(request.scheduledOn() == null
                ? ReturnPickup.Status.REQUESTED : ReturnPickup.Status.SCHEDULED);

        ReturnPickup saved = pickupRepository.save(pickup);
        auditService.record("ReturnPickup", saved.getId(), AuditLog.Action.CREATE,
                "Return " + saved.getPickupNo() + " requested for order " + order.getOrderNo());
        return toResponse(saved);
    }

    @Transactional
    public ReturnPickupResponse markPickedUp(Long id) {
        ReturnPickup pickup = requirePickup(id);
        if (pickup.getStatus() != ReturnPickup.Status.REQUESTED
                && pickup.getStatus() != ReturnPickup.Status.SCHEDULED) {
            throw new BusinessRuleException("INVALID_STATE", "This return is " + pickup.getStatus());
        }
        pickup.setStatus(ReturnPickup.Status.PICKED_UP);
        pickup.setPickedUpAt(Instant.now());
        return toResponse(pickupRepository.save(pickup));
    }

    @Transactional
    public ReturnPickupResponse markReceived(Long id) {
        ReturnPickup pickup = requirePickup(id);
        if (pickup.getStatus() != ReturnPickup.Status.PICKED_UP) {
            throw new BusinessRuleException("INVALID_STATE", "Mark the return as picked up first");
        }
        pickup.setStatus(ReturnPickup.Status.RECEIVED);
        pickup.setReceivedAtWarehouseAt(Instant.now());
        return toResponse(pickupRepository.save(pickup));
    }

    /**
     * Warehouse inspection. Only goods in good condition and marked restockable
     * go back on the shelf, and never from an expired batch.
     */
    @Transactional
    public ReturnPickupResponse inspect(Long id, ReturnInspectionRequest request) {
        ReturnPickup pickup = requirePickup(id);
        if (pickup.getStatus() != ReturnPickup.Status.RECEIVED) {
            throw new BusinessRuleException("INVALID_STATE", "Receive the return at the warehouse first");
        }
        ReturnPickup.Condition condition = ReturnPickup.Condition.valueOf(
                request.condition().trim().toUpperCase());

        pickup.setConditionOnReceipt(condition);
        pickup.setInspectedBy(SecurityUtils.currentUserId());
        pickup.setNotes(request.notes());
        pickup.setStatus(ReturnPickup.Status.INSPECTED);

        boolean restock = request.restockable() && condition == ReturnPickup.Condition.GOOD;
        pickup.setRestockable(restock);

        if (restock) {
            restockItems(pickup);
            pickup.setRestockedAt(Instant.now());
        }
        ReturnPickup saved = pickupRepository.save(pickup);
        auditService.record("ReturnPickup", id, AuditLog.Action.UPDATE,
                "Inspected: " + condition + (restock ? ", restocked" : ", not restocked"));
        return toResponse(saved);
    }

    private void restockItems(ReturnPickup pickup) {
        for (OrderItem item : orderService.items(pickup.getOrderId())) {
            int quantity = item.getReturnedQuantity() > 0 ? item.getReturnedQuantity() : item.getQuantity();
            if (item.getBatchId() == null) {
                continue;
            }
            try {
                stockService.returnToStock(item.getBatchId(), quantity, "RETURN", pickup.getId(),
                        "Return " + pickup.getPickupNo() + " passed inspection");
            } catch (BusinessRuleException ex) {
                log.warn("Could not restock {} from return {}: {}", item.getMedicineName(),
                        pickup.getPickupNo(), ex.getMessage());
            }
        }
    }

    @Transactional
    public ReturnPickupResponse cancel(Long id) {
        ReturnPickup pickup = requirePickup(id);
        if (pickup.getStatus() == ReturnPickup.Status.INSPECTED
                || pickup.getStatus() == ReturnPickup.Status.RECEIVED) {
            throw new BusinessRuleException("INVALID_STATE", "This return is already at the warehouse");
        }
        pickup.setStatus(ReturnPickup.Status.CANCELLED);
        return toResponse(pickupRepository.save(pickup));
    }

    public Page<ReturnPickupResponse> list(ReturnPickup.Status status, Pageable pageable) {
        Page<ReturnPickup> page = status == null
                ? pickupRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable)
                : pickupRepository.findByStatusAndDeletedAtIsNullOrderByCreatedAtAsc(status, pageable);
        return page.map(this::toResponse);
    }

    public List<ReturnPickupResponse> forOrder(Long orderId) {
        return pickupRepository.findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(orderId).stream()
                .map(this::toResponse).toList();
    }

    // -------------------------------------------------------------- helpers

    private ReturnPickup requirePickup(Long id) {
        return pickupRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Return pickup", id));
    }

    private AgentResponse toAgentResponse(DeliveryAgent agent) {
        long active = shipmentRepository.search(null, agent.getId(),
                        org.springframework.data.domain.PageRequest.of(0, 500))
                .getContent().stream().filter(Shipment::isActive).count();
        return new AgentResponse(agent.getId(), agent.getAgentType().name(), agent.getName(),
                agent.getCourierCompany(), agent.getPhone(), agent.getVehicleType(),
                agent.getVehicleNumber(), agent.getServiceAreas(), agent.isCanCollectCod(),
                agent.getCodLimit(), agent.isActive(), active);
    }

    private ReturnPickupResponse toResponse(ReturnPickup pickup) {
        Order order = orderService.requireOrder(pickup.getOrderId());
        String agentName = pickup.getAgentId() == null ? null
                : agentRepository.findByIdAndDeletedAtIsNull(pickup.getAgentId())
                        .map(DeliveryAgent::getName).orElse(null);
        return new ReturnPickupResponse(pickup.getId(), pickup.getPickupNo(), pickup.getOrderId(),
                order.getOrderNo(), pickup.getShipmentId(), pickup.getRefundId(), pickup.getAgentId(),
                agentName, pickup.getReason(), pickup.getReasonCode().name(), pickup.getScheduledOn(),
                pickup.getPickedUpAt(), pickup.getReceivedAtWarehouseAt(), pickup.getStatus().name(),
                pickup.getConditionOnReceipt() == null ? null : pickup.getConditionOnReceipt().name(),
                pickup.isRestockable(), pickup.getRestockedAt(), pickup.getNotes());
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
