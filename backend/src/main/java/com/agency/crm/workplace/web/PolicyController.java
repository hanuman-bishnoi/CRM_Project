package com.agency.crm.workplace.web;

import com.agency.crm.workplace.service.PolicyService;
import com.agency.crm.workplace.service.PolicyService.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/policies")
@RequiredArgsConstructor
public class PolicyController {
    private final PolicyService policies;

    @GetMapping
    @PreAuthorize("hasAuthority('POLICY_VIEW')")
    public List<PolicyView> feed(@RequestParam(defaultValue = "false") boolean pendingOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return policies.feed(pendingOnly, page, size);
    }

    @GetMapping("/versions/{code}")
    @PreAuthorize("hasAnyAuthority('POLICY_EDIT', 'POLICY_TRACK')")
    public List<PolicyView> versions(@PathVariable String code) {
        return policies.versions(code);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('POLICY_CREATE')")
    @ResponseStatus(HttpStatus.CREATED)
    public PolicyView create(@Valid @RequestBody PolicyRequest request) {
        return policies.create(request);
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('POLICY_EDIT')")
    public PolicyView publish(@PathVariable Long id) {
        return policies.publish(id);
    }

    @PostMapping("/{id}/acknowledge")
    @PreAuthorize("hasAuthority('POLICY_ACKNOWLEDGE')")
    public PolicyView acknowledge(@PathVariable Long id, @Valid @RequestBody AcknowledgeRequest request) {
        return policies.acknowledge(id, request);
    }

    @GetMapping("/{id}/acknowledgements")
    @PreAuthorize("hasAuthority('POLICY_TRACK')")
    public List<Acknowledgement> acknowledgements(@PathVariable Long id,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return policies.acknowledgementReport(id, false, page, size);
    }

    @GetMapping("/{id}/pending")
    @PreAuthorize("hasAuthority('POLICY_TRACK')")
    public List<Acknowledgement> pending(@PathVariable Long id,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return policies.acknowledgementReport(id, true, page, size);
    }
}
