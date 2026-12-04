package com.agency.crm.hr.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.BulkResult;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.hr.dto.HrDtos.ApplyLeaveRequest;
import com.agency.crm.hr.dto.HrDtos.LeaveBalanceResponse;
import com.agency.crm.hr.dto.HrDtos.LeaveDecisionRequest;
import com.agency.crm.hr.dto.HrDtos.LeaveRequestResponse;
import com.agency.crm.hr.entity.LeaveRequest;
import com.agency.crm.hr.service.LeaveService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/leaves")
@RequiredArgsConstructor
@Tag(name = "Leave", description = "Apply, approve and track leave balances")
public class LeaveController {

    private final LeaveService leaveService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_CREATE')")
    @Operation(summary = "Apply for leave",
            description = "Rejects a request beyond the available balance, an overlap with another "
                    + "live request, or a breach of the leave type's notice period.")
    public LeaveRequestResponse apply(@Valid @RequestBody ApplyLeaveRequest request) {
        return leaveService.apply(request);
    }

    @GetMapping("/my")
    @PreAuthorize("hasAuthority('LEAVE_VIEW')")
    public PageResponse<LeaveRequestResponse> myRequests(@PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(leaveService.myRequests(pageable));
    }

    @GetMapping("/my/balances")
    @PreAuthorize("hasAuthority('LEAVE_VIEW')")
    public List<LeaveBalanceResponse> myBalances(@RequestParam(required = false) Integer year) {
        return leaveService.myBalances(year);
    }

    @GetMapping("/balances/{employeeId}")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE') or hasAuthority('EMPLOYEE_VIEW')")
    public List<LeaveBalanceResponse> balances(@PathVariable Long employeeId,
                                               @RequestParam(required = false) Integer year) {
        return leaveService.balances(employeeId, year);
    }

    @GetMapping("/approvals")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    @Operation(summary = "Pending approval queue")
    public PageResponse<LeaveRequestResponse> approvals(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(leaveService.approvalQueue(pageable));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('LEAVE_APPROVE') or hasAuthority('LEAVE_EDIT')")
    @Operation(summary = "Team leave calendar: requests overlapping a date range")
    public PageResponse<LeaveRequestResponse> search(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) LeaveRequest.Status status,
            @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(leaveService.search(from, to, status, pageable));
    }

    @PatchMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    public LeaveRequestResponse approve(@PathVariable Long id,
                                        @RequestBody(required = false) LeaveDecisionRequest decision) {
        return leaveService.approve(id, decision);
    }

    @PatchMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    @Operation(summary = "Reject a request; a comment is required")
    public LeaveRequestResponse reject(@PathVariable Long id,
                                       @Valid @RequestBody LeaveDecisionRequest decision) {
        return leaveService.reject(id, decision);
    }

    @PatchMapping("/bulk/decision")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    public BulkResult bulkDecision(@Valid @RequestBody BulkDecisionRequest request) {
        var decision = new LeaveDecisionRequest(request.comment());
        if (request.action() == BulkAction.REJECT) {
            if (request.comment() == null || request.comment().isBlank()) {
                throw new BusinessRuleException("REASON_REQUIRED", "Add a comment when rejecting leave");
            }
            return BulkResult.apply(request.ids(), id -> leaveService.reject(id, decision));
        }
        return BulkResult.apply(request.ids(), id -> leaveService.approve(id, decision));
    }

    public enum BulkAction { APPROVE, REJECT }

    public record BulkDecisionRequest(@NotNull @Size(min = 1, max = 50) List<@NotNull @Positive Long> ids,
                                      @NotNull BulkAction action, @Size(max = 400) String comment) {}

    @PatchMapping("/{id}/withdraw")
    @PreAuthorize("hasAuthority('LEAVE_VIEW')")
    @Operation(summary = "Withdraw my own request and release the held balance")
    public LeaveRequestResponse withdraw(@PathVariable Long id) {
        return leaveService.withdraw(id);
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('LEAVE_EDIT')")
    @Operation(summary = "HR cancels an approved leave and returns the days")
    public LeaveRequestResponse cancel(@PathVariable Long id, @RequestParam String reason) {
        return leaveService.cancelAsHr(id, reason);
    }

    @GetMapping("/pending-count")
    @PreAuthorize("hasAuthority('LEAVE_APPROVE')")
    public ActionResponse pendingCount() {
        return ActionResponse.ok(String.valueOf(leaveService.pendingApprovalCount()));
    }
}
