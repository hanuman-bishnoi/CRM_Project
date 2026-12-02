package com.agency.crm.support.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.support.entity.ControlledDrugEntry;
import com.agency.crm.support.service.ControlledDrugRegisterService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/support/drug-register")
@RequiredArgsConstructor
public class ControlledDrugRegisterController {
    private final ControlledDrugRegisterService register;

    @GetMapping
    @PreAuthorize("hasAuthority('DRUG_REGISTER_VIEW')")
    public PageResponse<ControlledDrugEntry> list(@RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate through, @PageableDefault(sort = "id") Pageable page) {
        return PageResponse.of(register.list(from, through, page));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('DRUG_REGISTER_EXPORT')")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate through) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=controlled-drug-register.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(register.export(from, through));
    }
}
