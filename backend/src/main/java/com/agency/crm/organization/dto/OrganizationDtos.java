package com.agency.crm.organization.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public final class OrganizationDtos {

    private OrganizationDtos() {
    }

    public record BranchRequest(
            @NotBlank @Size(max = 30) String code,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 200) String addressLine1,
            @Size(max = 200) String addressLine2,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Pattern(regexp = "^\\d{2}$|^$", message = "State code must be 2 digits") String stateCode,
            @Pattern(regexp = "^\\d{6}$|^$", message = "PIN code must be 6 digits") String pincode,
            @Pattern(regexp = "^[6-9]\\d{9}$|^$", message = "Invalid mobile number") String phone,
            @Email @Size(max = 150) String email,
            @Pattern(regexp = "^[0-9A-Z]{15}$|^$", message = "Invalid GSTIN") String gstin,
            @Size(max = 60) String drugLicenseNo,
            Long headUserId,
            @Size(max = 500) String allowedIps,
            BigDecimal latitude,
            BigDecimal longitude,
            Integer geofenceMeters,
            boolean active
    ) {
    }

    public record BranchResponse(
            Long id, String code, String name, String city, String state, String stateCode,
            String pincode, String phone, String email, String gstin, String drugLicenseNo,
            Long headUserId, String headUserName, Integer geofenceMeters, boolean active,
            long employeeCount
    ) {
    }

    public record DepartmentRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 30) String code,
            Long branchId,
            Long headUserId,
            boolean active
    ) {
    }

    public record DepartmentResponse(
            Long id, String name, String code, Long branchId, String branchName,
            Long headUserId, String headUserName, boolean active
    ) {
    }

    public record DesignationRequest(
            @NotBlank @Size(max = 120) String name,
            Long departmentId,
            int levelOrder,
            boolean active
    ) {
    }

    public record DesignationResponse(
            Long id, String name, Long departmentId, String departmentName, int levelOrder, boolean active
    ) {
    }

    public record TeamRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 30) String code,
            Long branchId,
            Long departmentId,
            Long leaderId,
            @NotBlank String teamType,
            boolean autoAssignEnabled,
            boolean active,
            List<Long> memberUserIds
    ) {
    }

    public record TeamResponse(
            Long id, String name, String code, Long branchId, String branchName,
            Long departmentId, Long leaderId, String leaderName, String teamType,
            boolean autoAssignEnabled, boolean active, long memberCount, List<TeamMemberResponse> members
    ) {
    }

    public record TeamMemberResponse(
            Long id, Long userId, String userName, String roleCode, boolean leader, String joinedOn
    ) {
    }

    public record HierarchyNode(
            Long userId, String name, String roleCode, String designation,
            Long branchId, Long teamId, List<HierarchyNode> reports
    ) {
    }
}
