package com.agency.crm.organization.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.organization.dto.OrganizationDtos.BranchRequest;
import com.agency.crm.organization.dto.OrganizationDtos.BranchResponse;
import com.agency.crm.organization.dto.OrganizationDtos.DepartmentRequest;
import com.agency.crm.organization.dto.OrganizationDtos.DepartmentResponse;
import com.agency.crm.organization.dto.OrganizationDtos.DesignationRequest;
import com.agency.crm.organization.dto.OrganizationDtos.DesignationResponse;
import com.agency.crm.organization.dto.OrganizationDtos.HierarchyNode;
import com.agency.crm.organization.dto.OrganizationDtos.TeamRequest;
import com.agency.crm.organization.dto.OrganizationDtos.TeamResponse;
import com.agency.crm.organization.service.OrganizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Organization", description = "Branches, departments, designations, teams, hierarchy")
public class OrganizationController {

    private final OrganizationService organizationService;

    // ----------------------------------------------------------- branches

    @GetMapping("/branches")
    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public List<BranchResponse> listBranches(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return organizationService.listBranches(activeOnly);
    }

    @GetMapping("/branches/{id}")
    @PreAuthorize("hasAuthority('BRANCH_VIEW')")
    public BranchResponse getBranch(@PathVariable Long id) {
        return organizationService.getBranch(id);
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('BRANCH_CREATE')")
    public BranchResponse createBranch(@Valid @RequestBody BranchRequest request) {
        return organizationService.createBranch(request);
    }

    @PutMapping("/branches/{id}")
    @PreAuthorize("hasAuthority('BRANCH_EDIT')")
    public BranchResponse updateBranch(@PathVariable Long id, @Valid @RequestBody BranchRequest request) {
        return organizationService.updateBranch(id, request);
    }

    @DeleteMapping("/branches/{id}")
    @PreAuthorize("hasAuthority('BRANCH_DELETE')")
    public ActionResponse deleteBranch(@PathVariable Long id) {
        organizationService.deleteBranch(id);
        return ActionResponse.ok("Branch deleted");
    }

    // -------------------------------------------------------- departments

    @GetMapping("/departments")
    @PreAuthorize("hasAuthority('DEPARTMENT_VIEW')")
    public List<DepartmentResponse> listDepartments(@RequestParam(required = false) Long branchId) {
        return organizationService.listDepartments(branchId);
    }

    @PostMapping("/departments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DEPARTMENT_CREATE')")
    public DepartmentResponse createDepartment(@Valid @RequestBody DepartmentRequest request) {
        return organizationService.createDepartment(request);
    }

    @PutMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('DEPARTMENT_EDIT')")
    public DepartmentResponse updateDepartment(@PathVariable Long id,
                                               @Valid @RequestBody DepartmentRequest request) {
        return organizationService.updateDepartment(id, request);
    }

    @DeleteMapping("/departments/{id}")
    @PreAuthorize("hasAuthority('DEPARTMENT_DELETE')")
    public ActionResponse deleteDepartment(@PathVariable Long id) {
        organizationService.deleteDepartment(id);
        return ActionResponse.ok("Department deleted");
    }

    // ------------------------------------------------------- designations

    @GetMapping("/designations")
    @PreAuthorize("hasAuthority('DESIGNATION_VIEW')")
    public List<DesignationResponse> listDesignations(@RequestParam(required = false) Long departmentId) {
        return organizationService.listDesignations(departmentId);
    }

    @PostMapping("/designations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DESIGNATION_CREATE')")
    public DesignationResponse createDesignation(@Valid @RequestBody DesignationRequest request) {
        return organizationService.createDesignation(request);
    }

    @PutMapping("/designations/{id}")
    @PreAuthorize("hasAuthority('DESIGNATION_EDIT')")
    public DesignationResponse updateDesignation(@PathVariable Long id,
                                                 @Valid @RequestBody DesignationRequest request) {
        return organizationService.updateDesignation(id, request);
    }

    @DeleteMapping("/designations/{id}")
    @PreAuthorize("hasAuthority('DESIGNATION_DELETE')")
    public ActionResponse deleteDesignation(@PathVariable Long id) {
        organizationService.deleteDesignation(id);
        return ActionResponse.ok("Designation deleted");
    }

    // -------------------------------------------------------------- teams

    @GetMapping("/teams")
    @PreAuthorize("hasAuthority('TEAM_VIEW')")
    public List<TeamResponse> listTeams(@RequestParam(required = false) Long branchId) {
        return organizationService.listTeams(branchId);
    }

    @GetMapping("/teams/{id}")
    @PreAuthorize("hasAuthority('TEAM_VIEW')")
    @Operation(summary = "Team detail with members")
    public TeamResponse getTeam(@PathVariable Long id) {
        return organizationService.getTeam(id);
    }

    @PostMapping("/teams")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TEAM_CREATE')")
    public TeamResponse createTeam(@Valid @RequestBody TeamRequest request) {
        return organizationService.createTeam(request);
    }

    @PutMapping("/teams/{id}")
    @PreAuthorize("hasAuthority('TEAM_EDIT')")
    public TeamResponse updateTeam(@PathVariable Long id, @Valid @RequestBody TeamRequest request) {
        return organizationService.updateTeam(id, request);
    }

    @PostMapping("/teams/{id}/members")
    @PreAuthorize("hasAuthority('TEAM_EDIT')")
    @Operation(summary = "Add a member to a team")
    public ActionResponse addMember(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = Long.valueOf(String.valueOf(body.get("userId")));
        boolean asLeader = Boolean.parseBoolean(String.valueOf(body.getOrDefault("leader", false)));
        organizationService.addMember(id, userId, asLeader);
        return ActionResponse.ok("Member added");
    }

    @DeleteMapping("/teams/{id}/members/{userId}")
    @PreAuthorize("hasAuthority('TEAM_EDIT')")
    public ActionResponse removeMember(@PathVariable Long id, @PathVariable Long userId) {
        organizationService.removeMember(id, userId);
        return ActionResponse.ok("Member removed");
    }

    @DeleteMapping("/teams/{id}")
    @PreAuthorize("hasAuthority('TEAM_DELETE')")
    public ActionResponse deleteTeam(@PathVariable Long id) {
        organizationService.deleteTeam(id);
        return ActionResponse.ok("Team deleted");
    }

    // ---------------------------------------------------------- hierarchy

    @GetMapping("/organization/hierarchy")
    @PreAuthorize("hasAuthority('USER_VIEW')")
    @Operation(summary = "Reporting tree: Admin > Manager > TL > Executive")
    public List<HierarchyNode> hierarchy() {
        return organizationService.hierarchy();
    }
}
