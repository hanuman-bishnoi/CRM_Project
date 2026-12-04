package com.agency.crm.hr.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.crypto.PiiMasker;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.hr.dto.HrDtos.EmployeeDocumentRequest;
import com.agency.crm.hr.dto.HrDtos.EmployeeDocumentResponse;
import com.agency.crm.hr.dto.HrDtos.EmployeeRequest;
import com.agency.crm.hr.dto.HrDtos.EmployeeResponse;
import com.agency.crm.hr.dto.HrDtos.ExitEmployeeRequest;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.entity.EmployeeDocument;
import com.agency.crm.hr.repository.EmployeeDocumentRepository;
import com.agency.crm.hr.repository.EmployeeRepository;
import com.agency.crm.organization.entity.Branch;
import com.agency.crm.organization.entity.Department;
import com.agency.crm.organization.entity.Designation;
import com.agency.crm.organization.repository.BranchRepository;
import com.agency.crm.organization.repository.DepartmentRepository;
import com.agency.crm.organization.repository.DesignationRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Employee master, documents and exit handling (blueprint module 6). */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final EmployeeDocumentRepository documentRepository;
    private final BranchRepository branchRepository;
    private final DepartmentRepository departmentRepository;
    private final DesignationRepository designationRepository;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final AuditService auditService;
    private final DataScopeResolver scopes;

    public Page<EmployeeResponse> search(String query, Long branchId, Long departmentId,
                                         Employee.Status status, Pageable pageable) {
        Specification<Employee> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (query != null && !query.isBlank()) {
                String like = "%" + query.trim().toLowerCase() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("firstName")), like),
                        builder.like(builder.lower(root.get("lastName")), like),
                        builder.like(builder.lower(root.get("employeeCode")), like),
                        builder.like(root.get("personalPhone"), like)));
            }
            if (branchId != null) {
                predicates.add(builder.equal(root.get("branchId"), branchId));
            }
            if (departmentId != null) {
                predicates.add(builder.equal(root.get("departmentId"), departmentId));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return employeeRepository.findAll(specification, pageable).map(this::toResponse);
    }

    public EmployeeResponse get(Long id) {
        return toResponse(requireEmployee(id));
    }

    public EmployeeResponse me() {
        Long userId = SecurityUtils.requireUserId();
        return toResponse(employeeRepository.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessRuleException("NO_EMPLOYEE_RECORD",
                        "Your login is not linked to an employee record")));
    }

    @Transactional
    public EmployeeResponse create(EmployeeRequest request) {
        String code = request.employeeCode() == null || request.employeeCode().isBlank()
                ? nextEmployeeCode()
                : request.employeeCode().trim().toUpperCase();

        if (employeeRepository.existsByEmployeeCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("Employee code " + code + " is already in use");
        }
        if (request.userId() != null) {
            employeeRepository.findByUserIdAndDeletedAtIsNull(request.userId())
                    .ifPresent(existing -> {
                        throw new DuplicateException("That login is already linked to "
                                + existing.fullName(), "userId", request.userId(), existing.getId());
                    });
            userRepository.findByIdAndDeletedAtIsNull(request.userId())
                    .orElseThrow(() -> new NotFoundException("User", request.userId()));
        }

        Employee employee = new Employee();
        employee.setEmployeeCode(code);
        apply(employee, request);

        Employee saved = employeeRepository.save(employee);
        auditService.record("Employee", saved.getId(), AuditLog.Action.CREATE,
                "Created employee " + saved.getEmployeeCode() + " - " + saved.fullName());
        return toResponse(saved);
    }

    @Transactional
    public EmployeeResponse update(Long id, EmployeeRequest request) {
        Employee employee = requireEmployee(id);
        if (request.userId() != null && !request.userId().equals(employee.getUserId())) {
            employeeRepository.findByUserIdAndDeletedAtIsNull(request.userId())
                    .filter(existing -> !existing.getId().equals(id))
                    .ifPresent(existing -> {
                        throw new DuplicateException("That login is already linked to "
                                + existing.fullName(), "userId", request.userId(), existing.getId());
                    });
        }
        apply(employee, request);
        Employee saved = employeeRepository.save(employee);
        auditService.record("Employee", id, AuditLog.Action.UPDATE,
                "Updated employee " + saved.getEmployeeCode());
        return toResponse(saved);
    }

    @Transactional
    public EmployeeResponse confirm(Long id, LocalDate confirmedOn) {
        Employee employee = requireEmployee(id);
        employee.setConfirmedOn(confirmedOn == null ? LocalDate.now() : confirmedOn);
        Employee saved = employeeRepository.save(employee);
        auditService.record("Employee", id, AuditLog.Action.UPDATE,
                "Confirmed on " + saved.getConfirmedOn());
        return toResponse(saved);
    }

    /** Exit flow. Pending assets are reported so HR can collect them. */
    @Transactional
    public EmployeeResponse exit(Long id, ExitEmployeeRequest request) {
        Employee employee = requireEmployee(id);
        if (request.exitDate().isBefore(employee.getJoinedOn())) {
            throw new BusinessRuleException("INVALID_EXIT_DATE",
                    "Exit date cannot be before the joining date");
        }

        employee.setExitDate(request.exitDate());
        employee.setExitReason(request.reason());
        employee.setStatus(Employee.Status.EXITED);
        Employee saved = employeeRepository.save(employee);

        if (request.deactivateUser() && employee.getUserId() != null) {
            userRepository.findByIdAndDeletedAtIsNull(employee.getUserId()).ifPresent(user -> {
                user.setStatus(User.Status.INACTIVE);
                userRepository.save(user);
            });
        }

        auditService.record("Employee", id, AuditLog.Action.STATUS_CHANGE,
                "Exited on " + request.exitDate() + ": " + request.reason());
        return toResponse(saved);
    }

    @Transactional
    public void softDelete(Long id) {
        Employee employee = requireEmployee(id);
        employee.softDelete();
        employeeRepository.save(employee);
        auditService.record("Employee", id, AuditLog.Action.DELETE,
                "Deleted employee " + employee.getEmployeeCode());
    }

    // ----------------------------------------------------------- documents

    public List<EmployeeDocumentResponse> documents(Long employeeId) {
        requireDocumentAccess(employeeId);
        return documentRepository.findByEmployeeIdAndDeletedAtIsNullOrderByDocTypeAsc(employeeId).stream()
                .map(this::toDocumentResponse)
                .toList();
    }

    @Transactional
    public EmployeeDocumentResponse uploadDocument(Long employeeId, MultipartFile file,
                                                   EmployeeDocumentRequest request) {
        Employee employee = requireDocumentAccess(employeeId);
        FileUpload stored = fileService.upload(file, FileUpload.Category.DOCUMENT,
                "EMPLOYEE", employee.getId());

        EmployeeDocument document = new EmployeeDocument();
        document.setEmployeeId(employeeId);
        document.setDocType(parseDocType(request.docType()));
        document.setDocNumber(request.docNumber());
        document.setFileId(stored.getId());
        document.setIssuedOn(request.issuedOn());
        document.setExpiresOn(request.expiresOn());
        document.setNotes(request.notes());

        EmployeeDocument saved = documentRepository.save(document);
        auditService.record("EmployeeDocument", saved.getId(), AuditLog.Action.CREATE,
                "Uploaded " + saved.getDocType() + " for " + employee.getEmployeeCode());
        return toDocumentResponse(saved);
    }

    @Transactional
    public EmployeeDocumentResponse verifyDocument(Long documentId) {
        EmployeeDocument document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElseThrow(() -> new NotFoundException("Document", documentId));
        requireDocumentAccess(document.getEmployeeId());
        document.setVerified(true);
        document.setVerifiedBy(SecurityUtils.currentUserId());
        document.setVerifiedAt(Instant.now());
        return toDocumentResponse(documentRepository.save(document));
    }

    @Transactional
    public void deleteDocument(Long documentId) {
        EmployeeDocument document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .orElseThrow(() -> new NotFoundException("Document", documentId));
        requireDocumentAccess(document.getEmployeeId());
        document.softDelete();
        documentRepository.save(document);
        fileService.softDelete(document.getFileId());
    }

    @Transactional
    public FileService.FileContent downloadDocument(Long employeeId, Long documentId) {
        requireDocumentAccess(employeeId);
        var document = documentRepository.findByIdAndDeletedAtIsNull(documentId)
                .filter(candidate -> employeeId.equals(candidate.getEmployeeId()))
                .orElseThrow(() -> new NotFoundException("Document", documentId));
        var file = fileService.download(document.getFileId());
        auditService.recordSensitive("EmployeeDocument", documentId, AuditLog.Action.DOWNLOAD, "Downloaded employee document");
        return file;
    }

    private Employee requireDocumentAccess(Long employeeId) {
        Employee employee = requireEmployee(employeeId);
        var caller = SecurityUtils.requireUser();
        if (caller.getDataScope() == DataScope.ALL || (caller.getDataScope() == DataScope.BRANCH
                && caller.getBranchId() != null && caller.getBranchId().equals(employee.getBranchId()))
                || (employee.getUserId() != null && scopes.canAccessOwner(employee.getUserId()))) return employee;
        throw new AccessDeniedDataScopeException();
    }

    // -------------------------------------------------------------- counts

    public long headcount() {
        return employeeRepository.countByStatusAndDeletedAtIsNull(Employee.Status.ACTIVE);
    }

    public List<Employee> activeEmployees() {
        return employeeRepository.findByStatusAndDeletedAtIsNull(Employee.Status.ACTIVE);
    }

    public Employee requireEmployee(Long id) {
        return employeeRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Employee", id));
    }

    public Optional<Employee> findByUserId(Long userId) {
        return employeeRepository.findByUserIdAndDeletedAtIsNull(userId);
    }

    // ------------------------------------------------------------- helpers

    private void apply(Employee employee, EmployeeRequest request) {
        employee.setUserId(request.userId());
        employee.setFirstName(request.firstName().trim());
        employee.setLastName(blankToNull(request.lastName()));
        employee.setDateOfBirth(request.dateOfBirth());
        employee.setGender(parseGender(request.gender()));
        employee.setPersonalEmail(blankToNull(request.personalEmail()));
        employee.setPersonalPhone(blankToNull(request.personalPhone()));
        employee.setEmergencyContactName(blankToNull(request.emergencyContactName()));
        employee.setEmergencyContactPhone(blankToNull(request.emergencyContactPhone()));
        employee.setBloodGroup(blankToNull(request.bloodGroup()));
        employee.setMaritalStatus(blankToNull(request.maritalStatus()));
        employee.setCurrentAddress(request.currentAddress());
        employee.setPermanentAddress(request.permanentAddress());
        employee.setCity(request.city());
        employee.setState(request.state());
        employee.setPincode(blankToNull(request.pincode()));
        employee.setPan(blankToNull(request.pan()));
        employee.setAadhaar(blankToNull(request.aadhaar()));
        employee.setBankAccountNumber(blankToNull(request.bankAccountNumber()));
        employee.setBankIfsc(blankToNull(request.bankIfsc()));
        employee.setBankName(blankToNull(request.bankName()));
        employee.setUanNumber(blankToNull(request.uanNumber()));
        employee.setEsicNumber(blankToNull(request.esicNumber()));
        employee.setBranchId(request.branchId());
        employee.setDepartmentId(request.departmentId());
        employee.setDesignationId(request.designationId());
        employee.setReportingTo(request.reportingTo());
        employee.setEmploymentType(parseEmploymentType(request.employmentType()));
        employee.setJoinedOn(request.joinedOn());
        employee.setProbationTill(request.probationTill());
    }

    private String nextEmployeeCode() {
        long count = employeeRepository.count() + 1;
        String candidate = "EMP%04d".formatted(count);
        while (employeeRepository.existsByEmployeeCodeAndDeletedAtIsNull(candidate)) {
            count++;
            candidate = "EMP%04d".formatted(count);
        }
        return candidate;
    }

    private EmployeeResponse toResponse(Employee employee) {
        Branch branch = employee.getBranchId() == null ? null
                : branchRepository.findByIdAndDeletedAtIsNull(employee.getBranchId()).orElse(null);
        Department department = employee.getDepartmentId() == null ? null
                : departmentRepository.findByIdAndDeletedAtIsNull(employee.getDepartmentId()).orElse(null);
        Designation designation = employee.getDesignationId() == null ? null
                : designationRepository.findByIdAndDeletedAtIsNull(employee.getDesignationId()).orElse(null);
        String managerName = employee.getReportingTo() == null ? null
                : employeeRepository.findByIdAndDeletedAtIsNull(employee.getReportingTo())
                        .map(Employee::fullName).orElse(null);

        int years = (int) ChronoUnit.YEARS.between(employee.getJoinedOn(),
                employee.getExitDate() == null ? LocalDate.now() : employee.getExitDate());

        return new EmployeeResponse(employee.getId(), employee.getUserId(), employee.getEmployeeCode(),
                employee.getFirstName(), employee.getLastName(), employee.fullName(),
                employee.getDateOfBirth(),
                employee.getGender() == null ? null : employee.getGender().name(),
                employee.getPersonalEmail(), employee.getPersonalPhone(), employee.getBloodGroup(),
                employee.getCity(), employee.getState(),
                PiiMasker.identifier(employee.getPan()),
                PiiMasker.identifier(employee.getAadhaar()),
                PiiMasker.bankAccount(employee.getBankAccountNumber()), employee.getBankName(),
                employee.getBranchId(), branch == null ? null : branch.getName(),
                employee.getDepartmentId(), department == null ? null : department.getName(),
                employee.getDesignationId(), designation == null ? null : designation.getName(),
                employee.getReportingTo(), managerName, employee.getEmploymentType().name(),
                employee.getJoinedOn(), employee.getProbationTill(), employee.getConfirmedOn(),
                employee.getExitDate(), employee.getStatus().name(), employee.getPhotoFileId(), years);
    }

    private EmployeeDocumentResponse toDocumentResponse(EmployeeDocument document) {
        String verifiedBy = document.getVerifiedBy() == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(document.getVerifiedBy())
                        .map(User::getName).orElse(null);
        boolean expiringSoon = document.getExpiresOn() != null
                && !document.getExpiresOn().isAfter(LocalDate.now().plusDays(30));
        return new EmployeeDocumentResponse(document.getId(), document.getDocType().name(),
                document.getDocNumber(), document.getFileId(), document.getIssuedOn(),
                document.getExpiresOn(), document.isVerified(), verifiedBy, document.getNotes(),
                expiringSoon);
    }

    private Employee.Gender parseGender(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Employee.Gender.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_GENDER", "Gender must be MALE, FEMALE or OTHER");
        }
    }

    private Employee.EmploymentType parseEmploymentType(String raw) {
        try {
            return Employee.EmploymentType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_EMPLOYMENT_TYPE",
                    "Employment type must be FULL_TIME, PART_TIME, CONTRACT, INTERN or CONSULTANT");
        }
    }

    private EmployeeDocument.DocType parseDocType(String raw) {
        try {
            return EmployeeDocument.DocType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_DOC_TYPE", "Unsupported document type: " + raw);
        }
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
    }
}
