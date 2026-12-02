package com.agency.crm.delivery.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.AgentRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.AgentResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.CreateShipmentRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.DeliveryDashboard;
import com.agency.crm.delivery.dto.DeliveryDtos.ProofRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.ProofResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.ReturnInspectionRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.ReturnPickupRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.ReturnPickupResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.ShipmentBoard;
import com.agency.crm.delivery.dto.DeliveryDtos.ShipmentResponse;
import com.agency.crm.delivery.dto.DeliveryDtos.ShipmentStatusRequest;
import com.agency.crm.delivery.dto.DeliveryDtos.StatusHistoryItem;
import com.agency.crm.delivery.dto.DeliveryDtos.UpdateShipmentRequest;
import com.agency.crm.delivery.entity.ReturnPickup;
import com.agency.crm.delivery.entity.Shipment;
import com.agency.crm.delivery.service.ReturnPickupService;
import com.agency.crm.delivery.service.ShipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Delivery", description = "Shipments with manual status, agents and returns")
public class DeliveryController {

    private final ShipmentService shipmentService;
    private final ReturnPickupService returnService;

    // ------------------------------------------------------------ shipments

    @PostMapping("/orders/{orderId}/shipment")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIPMENT_CREATE')")
    @Operation(summary = "Create a shipment for a packed order")
    public ShipmentResponse create(@PathVariable Long orderId,
                                   @Valid @RequestBody CreateShipmentRequest request) {
        return shipmentService.create(orderId, request);
    }

    @GetMapping("/orders/{orderId}/shipments")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    public List<ShipmentResponse> forOrder(@PathVariable Long orderId) {
        return shipmentService.forOrder(orderId);
    }

    @GetMapping("/shipments")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    public PageResponse<ShipmentResponse> list(@RequestParam(required = false) Shipment.Status status,
                                               @RequestParam(required = false) Long agentId,
                                               @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(shipmentService.search(status, agentId, pageable));
    }

    @GetMapping("/shipments/board")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    @Operation(summary = "Packed, dispatched, out for delivery and failed columns")
    public ShipmentBoard board() {
        return shipmentService.board();
    }

    @GetMapping("/shipments/dashboard")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    public DeliveryDashboard dashboard() {
        return shipmentService.dashboard();
    }

    @GetMapping("/shipments/{id}")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    public ShipmentResponse get(@PathVariable Long id) {
        return shipmentService.get(id);
    }

    @PutMapping("/shipments/{id}")
    @PreAuthorize("hasAuthority('SHIPMENT_EDIT')")
    public ShipmentResponse update(@PathVariable Long id, @Valid @RequestBody UpdateShipmentRequest request) {
        return shipmentService.update(id, request);
    }

    @PatchMapping("/shipments/{id}/status")
    @PreAuthorize("hasAuthority('SHIPMENT_STATUS_CHANGE')")
    @Operation(summary = "Update the status by hand",
            description = "Dispatch ships the order and deducts stock; delivery records any COD cash; "
                    + "a failed attempt needs a reason, and three failures force a return.")
    public ShipmentResponse updateStatus(@PathVariable Long id,
                                         @Valid @RequestBody ShipmentStatusRequest request) {
        return shipmentService.updateStatus(id, request);
    }

    @GetMapping("/shipments/{id}/history")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    public List<StatusHistoryItem> history(@PathVariable Long id) {
        return shipmentService.history(id);
    }

    @PostMapping(path = "/shipments/{id}/proof", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIPMENT_STATUS_CHANGE')")
    @Operation(summary = "Upload a delivery photo or signature (optional)")
    public ProofResponse addProof(@PathVariable Long id,
                                  @RequestParam(value = "file", required = false) MultipartFile file,
                                  @Valid @RequestPart("meta") ProofRequest meta) {
        return shipmentService.addProof(id, meta, file);
    }

    @GetMapping("/shipments/{id}/proofs")
    @PreAuthorize("hasAuthority('SHIPMENT_VIEW')")
    public List<ProofResponse> proofs(@PathVariable Long id) {
        return shipmentService.proofs(id);
    }

    // --------------------------------------------------------------- agents

    @GetMapping("/delivery-agents")
    @PreAuthorize("hasAuthority('DELIVERY_AGENT_VIEW')")
    public List<AgentResponse> agents(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return returnService.agents(activeOnly);
    }

    @PostMapping("/delivery-agents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DELIVERY_AGENT_CREATE')")
    public AgentResponse createAgent(@Valid @RequestBody AgentRequest request) {
        return returnService.createAgent(request);
    }

    @PutMapping("/delivery-agents/{id}")
    @PreAuthorize("hasAuthority('DELIVERY_AGENT_EDIT')")
    public AgentResponse updateAgent(@PathVariable Long id, @Valid @RequestBody AgentRequest request) {
        return returnService.updateAgent(id, request);
    }

    @DeleteMapping("/delivery-agents/{id}")
    @PreAuthorize("hasAuthority('DELIVERY_AGENT_EDIT')")
    public ActionResponse deactivateAgent(@PathVariable Long id) {
        returnService.deactivateAgent(id);
        return ActionResponse.ok("Agent deactivated");
    }

    // -------------------------------------------------------------- returns

    @GetMapping("/returns")
    @PreAuthorize("hasAuthority('RETURN_VIEW')")
    public PageResponse<ReturnPickupResponse> returns(@RequestParam(required = false) ReturnPickup.Status status,
                                                      @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(returnService.list(status, pageable));
    }

    @PostMapping("/returns")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('RETURN_CREATE')")
    public ReturnPickupResponse requestReturn(@Valid @RequestBody ReturnPickupRequest request) {
        return returnService.request(request);
    }

    @PatchMapping("/returns/{id}/picked-up")
    @PreAuthorize("hasAuthority('RETURN_EDIT')")
    public ReturnPickupResponse pickedUp(@PathVariable Long id) {
        return returnService.markPickedUp(id);
    }

    @PatchMapping("/returns/{id}/received")
    @PreAuthorize("hasAuthority('RETURN_EDIT')")
    public ReturnPickupResponse received(@PathVariable Long id) {
        return returnService.markReceived(id);
    }

    @PatchMapping("/returns/{id}/inspect")
    @PreAuthorize("hasAuthority('RETURN_EDIT')")
    @Operation(summary = "Warehouse inspection; only good, restockable goods go back on the shelf")
    public ReturnPickupResponse inspect(@PathVariable Long id,
                                        @Valid @RequestBody ReturnInspectionRequest request) {
        return returnService.inspect(id, request);
    }

    @PatchMapping("/returns/{id}/cancel")
    @PreAuthorize("hasAuthority('RETURN_EDIT')")
    public ReturnPickupResponse cancel(@PathVariable Long id) {
        return returnService.cancel(id);
    }
}
