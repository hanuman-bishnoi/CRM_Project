package com.agency.crm.order.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.order.dto.OrderDtos.CancelOrderRequest;
import com.agency.crm.order.dto.OrderDtos.CreateOrderRequest;
import com.agency.crm.order.dto.OrderDtos.OrderListItem;
import com.agency.crm.order.dto.OrderDtos.OrderPreview;
import com.agency.crm.order.dto.OrderDtos.OrderResponse;
import com.agency.crm.order.dto.OrderDtos.OrderStatusHistoryItem;
import com.agency.crm.order.dto.OrderDtos.PaymentRequest;
import com.agency.crm.order.dto.OrderDtos.PaymentResponse;
import com.agency.crm.order.dto.OrderDtos.RefundRequest;
import com.agency.crm.order.dto.OrderDtos.RefundResponse;
import com.agency.crm.order.dto.OrderDtos.UpdateStatusRequest;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.service.OrderService;
import com.agency.crm.order.service.RefundService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
@Tag(name = "Orders", description = "Order creation, status, payments and refunds")
public class OrderController {

    private final OrderService orderService;
    private final RefundService refundService;

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('ORDER_CREATE')")
    @Operation(summary = "Price, tax, stock and Rx verdict before saving",
            description = "Lets the telecaller see the total and any blocked medicine without "
                    + "creating anything.")
    public OrderPreview preview(@Valid @RequestBody CreateOrderRequest request) {
        return orderService.preview(request);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ORDER_CREATE')")
    @Operation(summary = "Create an order",
            description = "Blocks Schedule H / H1 medicines without a verified prescription, "
                    + "FEFO allocates and reserves stock when confirmNow is true, and splits GST "
                    + "into CGST+SGST or IGST by place of supply.")
    public OrderResponse create(@Valid @RequestBody CreateOrderRequest request) {
        return orderService.create(request);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORDER_VIEW')")
    public PageResponse<OrderListItem> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Order.Status status,
            @RequestParam(required = false) Order.PaymentStatus paymentStatus,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @PageableDefault(size = 25, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return PageResponse.of(orderService.search(query, patientId, status, paymentStatus,
                from, to, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ORDER_VIEW')")
    public OrderResponse get(@PathVariable Long id) {
        return orderService.get(id);
    }

    @GetMapping("/patient/{patientId}")
    @PreAuthorize("hasAuthority('ORDER_VIEW')")
    public PageResponse<OrderListItem> forPatient(@PathVariable Long patientId,
                                                  @PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(orderService.forPatient(patientId, pageable));
    }

    @GetMapping("/pending-payments")
    @PreAuthorize("hasAuthority('PAYMENT_VIEW')")
    @Operation(summary = "Orders with money still outstanding (including COD)")
    public PageResponse<OrderListItem> pendingPayments(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(orderService.pendingPayments(pageable));
    }

    @GetMapping("/by-batch/{batchId}")
    @PreAuthorize("hasAuthority('ORDER_VIEW')")
    @Operation(summary = "Recall support: every order containing a given batch")
    public List<OrderListItem> byBatch(@PathVariable Long batchId) {
        return orderService.ordersWithBatch(batchId);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('ORDER_EDIT')")
    @Operation(summary = "Confirm a draft order and reserve stock (FEFO)")
    public OrderResponse confirm(@PathVariable Long id) {
        return orderService.confirm(id);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('ORDER_STATUS_CHANGE')")
    @Operation(summary = "Move the order along",
            description = "Only legal moves are accepted. SHIPPED deducts stock, CANCELLED "
                    + "releases the reservation.")
    public OrderResponse updateStatus(@PathVariable Long id,
                                      @Valid @RequestBody UpdateStatusRequest request) {
        return orderService.updateStatus(id, request);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('ORDER_CANCEL')")
    @Operation(summary = "Cancel an order and release its reserved stock")
    public OrderResponse cancel(@PathVariable Long id,
                                @Valid @RequestBody CancelOrderRequest request) {
        return orderService.cancel(id, request);
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('ORDER_VIEW')")
    public List<OrderStatusHistoryItem> history(@PathVariable Long id) {
        return orderService.history(id);
    }

    // ------------------------------------------------------------ payments

    @PostMapping("/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    @Operation(summary = "Record a payment manually",
            description = "Cash, UPI, card, COD, bank transfer or cheque. Overpayment is refused.")
    public PaymentResponse recordPayment(@PathVariable Long id,
                                         @Valid @RequestBody PaymentRequest request) {
        return orderService.recordPayment(id, request);
    }

    @GetMapping("/{id}/payments")
    @PreAuthorize("hasAuthority('PAYMENT_VIEW')")
    public List<PaymentResponse> payments(@PathVariable Long id) {
        return orderService.payments(id);
    }

    // ------------------------------------------------------------- refunds

    @PostMapping("/{id}/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REFUND_CREATE')")
    @Operation(summary = "Raise a refund, credit note or replacement")
    public RefundResponse requestRefund(@PathVariable Long id,
                                        @Valid @RequestBody RefundRequest request) {
        return refundService.request(id, request);
    }

    @GetMapping("/{id}/refunds")
    @PreAuthorize("hasAuthority('REFUND_VIEW')")
    public List<RefundResponse> refunds(@PathVariable Long id) {
        return refundService.forOrder(id);
    }
}
