package com.agency.crm.hr.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.hr.dto.HrDtos.MarkPaidRequest;
import com.agency.crm.hr.dto.HrDtos.PayrollRunRequest;
import com.agency.crm.hr.dto.HrDtos.PayrollRunResponse;
import com.agency.crm.hr.dto.HrDtos.PayslipResponse;
import com.agency.crm.hr.dto.HrDtos.SalaryStructureRequest;
import com.agency.crm.hr.dto.HrDtos.SalaryStructureResponse;
import com.agency.crm.hr.service.PayrollService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll")
@RequiredArgsConstructor
@Tag(name = "Payroll", description = "Salary structures, payroll run and payslips")
public class PayrollController {

    private final PayrollService payrollService;

    @GetMapping("/structures/{employeeId}")
    @PreAuthorize("hasAuthority('SALARY_VIEW')")
    public List<SalaryStructureResponse> structures(@PathVariable Long employeeId) {
        return payrollService.structures(employeeId);
    }

    @PostMapping("/structures")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SALARY_CREATE')")
    @Operation(summary = "Save a salary structure",
            description = "Closes the previous open structure automatically, so each date has one.")
    public SalaryStructureResponse saveStructure(@Valid @RequestBody SalaryStructureRequest request) {
        return payrollService.saveStructure(request);
    }

    @PostMapping("/run")
    @PreAuthorize("hasAuthority('PAYSLIP_GENERATE')")
    @Operation(summary = "Run payroll for a month",
            description = "Pay is prorated on present days plus paid leave out of the month's working "
                    + "days. Locked and paid payslips are never overwritten.")
    public PayrollRunResponse run(@Valid @RequestBody PayrollRunRequest request) {
        return payrollService.run(request);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYSLIP_VIEW')")
    public PageResponse<PayslipResponse> list(@RequestParam int year,
                                              @RequestParam int month,
                                              @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(payrollService.listForPeriod(year, month, pageable));
    }

    @GetMapping("/my")
    @PreAuthorize("hasAuthority('PAYSLIP_VIEW')")
    @Operation(summary = "My payslips")
    public PageResponse<PayslipResponse> myPayslips(@PageableDefault(size = 24) Pageable pageable) {
        return PageResponse.of(payrollService.myPayslips(pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYSLIP_VIEW')")
    public PayslipResponse get(@PathVariable Long id) {
        return payrollService.get(id);
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize("hasAuthority('PAYSLIP_VIEW')")
    @Operation(summary = "Payslip PDF")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        byte[] content = payrollService.pdf(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("payslip-" + id + ".pdf").build().toString())
                .body(content);
    }

    @PatchMapping("/{id}/lock")
    @PreAuthorize("hasAuthority('PAYSLIP_GENERATE')")
    @Operation(summary = "Lock a payslip so payroll cannot regenerate it")
    public PayslipResponse lock(@PathVariable Long id) {
        return payrollService.lock(id);
    }

    @PatchMapping("/{id}/paid")
    @PreAuthorize("hasAuthority('PAYSLIP_GENERATE')")
    public PayslipResponse markPaid(@PathVariable Long id, @Valid @RequestBody MarkPaidRequest request) {
        return payrollService.markPaid(id, request);
    }
}
