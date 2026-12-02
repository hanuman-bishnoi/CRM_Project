package com.agency.crm.patient.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.order.dto.OrderDtos.OrderListItem;
import com.agency.crm.order.service.OrderService;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionResponse;
import com.agency.crm.prescription.service.PrescriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/patients")
@RequiredArgsConstructor
public class PatientHistoryController {
    private final OrderService orders;
    private final PrescriptionService prescriptions;

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('PATIENT_VIEW') and hasAuthority('ORDER_VIEW') and hasAuthority('PRESCRIPTION_VIEW')")
    public History history(@PathVariable Long id, @PageableDefault(size = 20) Pageable page) {
        return new History(PageResponse.of(orders.forPatient(id, page)),
                PageResponse.of(prescriptions.forPatient(id, page)));
    }

    public record History(PageResponse<OrderListItem> orders, PageResponse<PrescriptionResponse> prescriptions) {}
}
