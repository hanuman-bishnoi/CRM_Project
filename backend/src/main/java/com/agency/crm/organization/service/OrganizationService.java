package com.agency.crm.organization.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.RoleRepository;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.organization.dto.OrganizationDtos.BranchRequest;
import com.agency.crm.organization.dto.OrganizationDtos.BranchResponse;
import com.agency.crm.organization.dto.OrganizationDtos.DepartmentRequest;
import com.agency.crm.organization.dto.OrganizationDtos.DepartmentResponse;
import com.agency.crm.organization.dto.OrganizationDtos.DesignationRequest;
import com.agency.crm.organization.dto.OrganizationDtos.DesignationResponse;
import com.agency.crm.organization.dto.OrganizationDtos.HierarchyNode;
import com.agency.crm.organization.dto.OrganizationDtos.TeamMemberResponse;
import com.agency.crm.organization.dto.OrganizationDtos.TeamRequest;
import com.agency.crm.organization.dto.OrganizationDtos.TeamResponse;
import com.agency.crm.organization.entity.Branch;
import com.agency.crm.organization.entity.Department;
import com.agency.crm.organization.entity.Designation;
import com.agency.crm.organization.entity.Team;
import com.agency.crm.organization.entity.TeamMember;
import com.agency.crm.organization.repository.BranchRepository;
import com.agency.crm.organization.repository.DepartmentRepository;
import com.agency.crm.organization.repository.DesignationRepository;
import com.agency.crm.organization.repository.TeamMemberRepository;
import com.agency.crm.organization.repository.TeamRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Branches, departments, designations, teams and the reporting hierarchy. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationService {

    private final BranchRepository branchRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuditService auditService;

    // ----------------------------------------------------------- branches

    public List<BranchResponse> listBranches(boolean activeOnly) {
        List<Branch> branches = activeOnly
                ? branchRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                : branchRepository.findByDeletedAtIsNullOrderByNameAsc();
        return branches.stream().map(this::toBranchResponse).toList();
    }

    public Branch getBranchEntity(Long id) {
        return branchRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Branch", id));
    }

    public BranchResponse getBranch(Long id) {
        return toBranchResponse(getBranchEntity(id));
    }

    @Transactional
    public BranchResponse createBranch(BranchRequest request) {
        if (branchRepository.existsByCodeAndDeletedAtIsNull(request.code().trim().toUpperCase())) {
            throw new DuplicateException("A branch with code " + request.code() + " already exists");
        }
        Branch branch = new Branch();
        applyBranch(branch, request);
        Branch saved = branchRepository.save(branch);
        auditService.record("Branch", saved.getId(), AuditLog.Action.CREATE, "Created branch " + saved.getName());
        return toBranchResponse(saved);
    }

    @Transactional
    public BranchResponse updateBranch(Long id, BranchRequest request) {
        Branch branch = getBranchEntity(id);
        branchRepository.findByCodeAndDeletedAtIsNull(request.code().trim().toUpperCase())
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new DuplicateException("Another branch already uses code " + request.code());
                });
        applyBranch(branch, request);
        Branch saved = branchRepository.save(branch);
        auditService.record("Branch", id, AuditLog.Action.UPDATE, "Updated branch " + saved.getName());
        return toBranchResponse(saved);
    }

    @Transactional
    public void deleteBranch(Long id) {
        Branch branch = getBranchEntity(id);
        long users = userRepository.findByBranchIdAndDeletedAtIsNull(id).size();
        if (users > 0) {
            throw new BusinessRuleException("BRANCH_IN_USE",
                    users + " user(s) belong to this branch. Move them first.");
        }
        branch.softDelete();
        branchRepository.save(branch);
        auditService.record("Branch", id, AuditLog.Action.DELETE, "Deleted branch " + branch.getName());
    }

    private void applyBranch(Branch branch, BranchRequest request) {
        branch.setCode(request.code().trim().toUpperCase());
        branch.setName(request.name().trim());
        branch.setAddressLine1(request.addressLine1());
        branch.setAddressLine2(request.addressLine2());
        branch.setCity(request.city());
        branch.setState(request.state());
        branch.setStateCode(blankToNull(request.stateCode()));
        branch.setPincode(blankToNull(request.pincode()));
        branch.setPhone(blankToNull(request.phone()));
        branch.setEmail(blankToNull(request.email()));
        branch.setGstin(blankToNull(request.gstin()));
        branch.setDrugLicenseNo(request.drugLicenseNo());
        branch.setHeadUserId(request.headUserId());
        branch.setAllowedIps(request.allowedIps());
        branch.setLatitude(request.latitude());
        branch.setLongitude(request.longitude());
        branch.setGeofenceMeters(request.geofenceMeters());
        branch.setActive(request.active());
    }

    private BranchResponse toBranchResponse(Branch branch) {
        return new BranchResponse(branch.getId(), branch.getCode(), branch.getName(), branch.getCity(),
                branch.getState(), branch.getStateCode(), branch.getPincode(), branch.getPhone(),
                branch.getEmail(), branch.getGstin(), branch.getDrugLicenseNo(), branch.getHeadUserId(),
                userName(branch.getHeadUserId()), branch.getGeofenceMeters(), branch.isActive(),
                userRepository.findByBranchIdAndDeletedAtIsNull(branch.getId()).size());
    }

    // -------------------------------------------------------- departments

    public List<DepartmentResponse> listDepartments(Long branchId) {
        List<Department> departments = branchId == null
                ? departmentRepository.findByDeletedAtIsNullOrderByNameAsc()
                : departmentRepository.findByBranchIdAndDeletedAtIsNullOrderByNameAsc(branchId);
        return departments.stream().map(this::toDepartmentResponse).toList();
    }

    @Transactional
    public DepartmentResponse createDepartment(DepartmentRequest request) {
        if (departmentRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A department named " + request.name() + " already exists");
        }
        Department department = new Department();
        applyDepartment(department, request);
        return toDepartmentResponse(departmentRepository.save(department));
    }

    @Transactional
    public DepartmentResponse updateDepartment(Long id, DepartmentRequest request) {
        Department department = departmentRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Department", id));
        applyDepartment(department, request);
        return toDepartmentResponse(departmentRepository.save(department));
    }

    @Transactional
    public void deleteDepartment(Long id) {
        Department department = departmentRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Department", id));
        department.softDelete();
        departmentRepository.save(department);
    }

    private void applyDepartment(Department department, DepartmentRequest request) {
        department.setName(request.name().trim());
        department.setCode(request.code());
        department.setBranchId(request.branchId());
        department.setHeadUserId(request.headUserId());
        department.setActive(request.active());
    }

    private DepartmentResponse toDepartmentResponse(Department department) {
        return new DepartmentResponse(department.getId(), department.getName(), department.getCode(),
                department.getBranchId(), branchName(department.getBranchId()),
                department.getHeadUserId(), userName(department.getHeadUserId()), department.isActive());
    }

    // ------------------------------------------------------- designations

    public List<DesignationResponse> listDesignations(Long departmentId) {
        List<Designation> designations = departmentId == null
                ? designationRepository.findByDeletedAtIsNullOrderByLevelOrderAscNameAsc()
                : designationRepository.findByDepartmentIdAndDeletedAtIsNullOrderByLevelOrderAsc(departmentId);
        return designations.stream()
                .map(designation -> new DesignationResponse(designation.getId(), designation.getName(),
                        designation.getDepartmentId(), departmentName(designation.getDepartmentId()),
                        designation.getLevelOrder(), designation.isActive()))
                .toList();
    }

    @Transactional
    public DesignationResponse createDesignation(DesignationRequest request) {
        if (designationRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A designation named " + request.name() + " already exists");
        }
        Designation designation = new Designation();
        designation.setName(request.name().trim());
        designation.setDepartmentId(request.departmentId());
        designation.setLevelOrder(request.levelOrder() <= 0 ? 100 : request.levelOrder());
        designation.setActive(request.active());
        Designation saved = designationRepository.save(designation);
        return new DesignationResponse(saved.getId(), saved.getName(), saved.getDepartmentId(),
                departmentName(saved.getDepartmentId()), saved.getLevelOrder(), saved.isActive());
    }

    @Transactional
    public DesignationResponse updateDesignation(Long id, DesignationRequest request) {
        Designation designation = designationRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Designation", id));
        designation.setName(request.name().trim());
        designation.setDepartmentId(request.departmentId());
        designation.setLevelOrder(request.levelOrder() <= 0 ? 100 : request.levelOrder());
        designation.setActive(request.active());
        Designation saved = designationRepository.save(designation);
        return new DesignationResponse(saved.getId(), saved.getName(), saved.getDepartmentId(),
                departmentName(saved.getDepartmentId()), saved.getLevelOrder(), saved.isActive());
    }

    @Transactional
    public void deleteDesignation(Long id) {
        Designation designation = designationRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Designation", id));
        designation.softDelete();
        designationRepository.save(designation);
    }

    // -------------------------------------------------------------- teams

    public List<TeamResponse> listTeams(Long branchId) {
        List<Team> teams = branchId == null
                ? teamRepository.findByDeletedAtIsNullOrderByNameAsc()
                : teamRepository.findByBranchIdAndDeletedAtIsNullOrderByNameAsc(branchId);
        return teams.stream().map(team -> toTeamResponse(team, false)).toList();
    }

    public Team getTeamEntity(Long id) {
        return teamRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Team", id));
    }

    public TeamResponse getTeam(Long id) {
        return toTeamResponse(getTeamEntity(id), true);
    }

    @Transactional
    public TeamResponse createTeam(TeamRequest request) {
        if (teamRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A team named " + request.name() + " already exists");
        }
        Team team = new Team();
        applyTeam(team, request);
        Team saved = teamRepository.save(team);
        syncMembers(saved, request.memberUserIds());
        auditService.record("Team", saved.getId(), AuditLog.Action.CREATE, "Created team " + saved.getName());
        return toTeamResponse(saved, true);
    }

    @Transactional
    public TeamResponse updateTeam(Long id, TeamRequest request) {
        Team team = getTeamEntity(id);
        applyTeam(team, request);
        Team saved = teamRepository.save(team);
        if (request.memberUserIds() != null) {
            syncMembers(saved, request.memberUserIds());
        }
        auditService.record("Team", id, AuditLog.Action.UPDATE, "Updated team " + saved.getName());
        return toTeamResponse(saved, true);
    }

    @Transactional
    public void deleteTeam(Long id) {
        Team team = getTeamEntity(id);
        long members = teamMemberRepository.countByTeamIdAndLeftOnIsNullAndDeletedAtIsNull(id);
        if (members > 0) {
            throw new BusinessRuleException("TEAM_IN_USE",
                    members + " member(s) are still in this team. Remove them first.");
        }
        team.softDelete();
        teamRepository.save(team);
    }

    @Transactional
    public void addMember(Long teamId, Long userId, boolean asLeader) {
        Team team = getTeamEntity(teamId);
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));

        teamMemberRepository.findByTeamIdAndUserIdAndLeftOnIsNullAndDeletedAtIsNull(teamId, userId)
                .ifPresent(existing -> {
                    throw new DuplicateException(user.getName() + " is already in this team");
                });

        TeamMember member = new TeamMember();
        member.setTeamId(teamId);
        member.setUserId(userId);
        member.setLeader(asLeader);
        teamMemberRepository.save(member);

        // Keep the denormalised pointer on users in step, since data scope reads it.
        user.setTeamId(teamId);
        userRepository.save(user);

        if (asLeader) {
            team.setLeaderId(userId);
            teamRepository.save(team);
        }
    }

    @Transactional
    public void removeMember(Long teamId, Long userId) {
        TeamMember member = teamMemberRepository
                .findByTeamIdAndUserIdAndLeftOnIsNullAndDeletedAtIsNull(teamId, userId)
                .orElseThrow(() -> new NotFoundException("That user is not in this team"));
        member.setLeftOn(LocalDate.now());
        teamMemberRepository.save(member);

        userRepository.findByIdAndDeletedAtIsNull(userId).ifPresent(user -> {
            if (teamId.equals(user.getTeamId())) {
                user.setTeamId(null);
                userRepository.save(user);
            }
        });

        Team team = getTeamEntity(teamId);
        if (userId.equals(team.getLeaderId())) {
            team.setLeaderId(null);
            teamRepository.save(team);
        }
    }

    private void applyTeam(Team team, TeamRequest request) {
        team.setName(request.name().trim());
        team.setCode(request.code());
        team.setBranchId(request.branchId());
        team.setDepartmentId(request.departmentId());
        team.setLeaderId(request.leaderId());
        team.setTeamType(parseTeamType(request.teamType()));
        team.setAutoAssignEnabled(request.autoAssignEnabled());
        team.setActive(request.active());
    }

    private void syncMembers(Team team, List<Long> memberUserIds) {
        if (memberUserIds == null) {
            return;
        }
        List<Long> current = teamMemberRepository.findActiveMemberIds(team.getId());

        current.stream()
                .filter(userId -> !memberUserIds.contains(userId))
                .forEach(userId -> removeMember(team.getId(), userId));

        memberUserIds.stream()
                .filter(userId -> !current.contains(userId))
                .forEach(userId -> addMember(team.getId(), userId,
                        userId.equals(team.getLeaderId())));
    }

    private TeamResponse toTeamResponse(Team team, boolean withMembers) {
        List<TeamMemberResponse> members = List.of();
        if (withMembers) {
            List<TeamMember> rows = teamMemberRepository
                    .findByTeamIdAndLeftOnIsNullAndDeletedAtIsNull(team.getId());
            Map<Long, User> users = userRepository.findAllById(
                            rows.stream().map(TeamMember::getUserId).toList()).stream()
                    .collect(Collectors.toMap(User::getId, Function.identity()));
            members = rows.stream()
                    .map(row -> {
                        User user = users.get(row.getUserId());
                        return new TeamMemberResponse(row.getId(), row.getUserId(),
                                user == null ? null : user.getName(),
                                user == null ? null : roleCode(user.getRoleId()),
                                row.isLeader(), row.getJoinedOn().toString());
                    })
                    .toList();
        }
        return new TeamResponse(team.getId(), team.getName(), team.getCode(), team.getBranchId(),
                branchName(team.getBranchId()), team.getDepartmentId(), team.getLeaderId(),
                userName(team.getLeaderId()), team.getTeamType().name(), team.isAutoAssignEnabled(),
                team.isActive(), teamMemberRepository.countByTeamIdAndLeftOnIsNullAndDeletedAtIsNull(team.getId()),
                members);
    }

    private Team.TeamType parseTeamType(String raw) {
        try {
            return Team.TeamType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_TEAM_TYPE",
                    "Team type must be one of TELECALLER, SALES, HR, PHARMACY, DELIVERY, SUPPORT, OTHER");
        }
    }

    // ---------------------------------------------------------- hierarchy

    /** Admin -> Manager -> TL -> Executive tree, built from users.reporting_to. */
    public List<HierarchyNode> hierarchy() {
        List<User> users = userRepository.findAll().stream()
                .filter(user -> !user.isDeleted() && user.getStatus() == User.Status.ACTIVE)
                .toList();

        Map<Long, List<User>> byManager = users.stream()
                .filter(user -> user.getReportingTo() != null)
                .collect(Collectors.groupingBy(User::getReportingTo));

        return users.stream()
                .filter(user -> user.getReportingTo() == null)
                .map(user -> buildNode(user, byManager, 0))
                .toList();
    }

    private HierarchyNode buildNode(User user, Map<Long, List<User>> byManager, int depth) {
        List<HierarchyNode> reports = depth >= 6 ? List.of()
                : byManager.getOrDefault(user.getId(), List.of()).stream()
                        .map(report -> buildNode(report, byManager, depth + 1))
                        .toList();
        return new HierarchyNode(user.getId(), user.getName(), roleCode(user.getRoleId()), null,
                user.getBranchId(), user.getTeamId(), new ArrayList<>(reports));
    }

    // ------------------------------------------------------------ helpers

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private String roleCode(Long roleId) {
        return roleId == null ? null
                : roleRepository.findByIdAndDeletedAtIsNull(roleId)
                        .map(com.agency.crm.auth.entity.Role::getCode).orElse(null);
    }

    private String branchName(Long branchId) {
        return branchId == null ? null
                : branchRepository.findByIdAndDeletedAtIsNull(branchId).map(Branch::getName).orElse(null);
    }

    private String departmentName(Long departmentId) {
        return departmentId == null ? null
                : departmentRepository.findByIdAndDeletedAtIsNull(departmentId)
                        .map(Department::getName).orElse(null);
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).filter(text -> !text.isBlank()).orElse(null);
    }
}
