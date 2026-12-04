package com.agency.crm.hr.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.hr.dto.HrDtos.EmployeeDocumentRequest;
import com.agency.crm.hr.dto.HrDtos.EmployeeDocumentResponse;
import com.agency.crm.hr.dto.HrDtos.EmployeeRequest;
import com.agency.crm.hr.dto.HrDtos.EmployeeResponse;
import com.agency.crm.hr.dto.HrDtos.ExitEmployeeRequest;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.service.EmployeeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
@Tag(name = "Employees", description = "Employee master, documents and exit")
public class HrController {

    private final EmployeeService employeeService;

    @GetMapping
    @PreAuthorize("hasAuthority('EMPLOYEE_VIEW')")
    @Operation(summary = "Employee directory with search and filters")
    public PageResponse<EmployeeResponse> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Employee.Status status,
            @PageableDefault(size = 25, sort = "firstName", direction = Sort.Direction.ASC)
            Pageable pageable) {
        return PageResponse.of(employeeService.search(query, branchId, departmentId, status, pageable));
    }

    @GetMapping("/me")
    @Operation(summary = "My own employee profile")
    public EmployeeResponse me() {
        return employeeService.me();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('EMPLOYEE_VIEW')")
    public EmployeeResponse get(@PathVariable Long id) {
        return employeeService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_CREATE')")
    @Operation(summary = "Create an employee",
            description = "PAN, Aadhaar and bank details are stored AES-256 encrypted and "
                    + "returned masked.")
    public EmployeeResponse create(@Valid @RequestBody EmployeeRequest request) {
        return employeeService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('EMPLOYEE_EDIT')")
    public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody EmployeeRequest request) {
        return employeeService.update(id, request);
    }

    @PatchMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('EMPLOYEE_EDIT')")
    @Operation(summary = "Confirm an employee after probation")
    public EmployeeResponse confirm(@PathVariable Long id,
                                    @RequestParam(required = false) LocalDate confirmedOn) {
        return employeeService.confirm(id, confirmedOn);
    }

    @PostMapping("/{id}/exit")
    @PreAuthorize("hasAuthority('EMPLOYEE_EDIT')")
    @Operation(summary = "Record an exit and optionally deactivate the login")
    public EmployeeResponse exit(@PathVariable Long id, @Valid @RequestBody ExitEmployeeRequest request) {
        return employeeService.exit(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('EMPLOYEE_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        employeeService.softDelete(id);
        return ActionResponse.ok("Employee deleted");
    }

    // ----------------------------------------------------------- documents

    @GetMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('EMPLOYEE_VIEW')")
    public List<EmployeeDocumentResponse> documents(@PathVariable Long id) {
        return employeeService.documents(id);
    }

    @GetMapping("/{id}/documents/{documentId}/download")
    @PreAuthorize("hasAuthority('EMPLOYEE_VIEW')")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.InputStreamResource> downloadDocument(
            @PathVariable Long id, @PathVariable Long documentId) {
        return com.agency.crm.system.web.PrivateFileResponse.download(employeeService.downloadDocument(id, documentId));
    }

    @PostMapping(path = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EMPLOYEE_EDIT')")
    public EmployeeDocumentResponse uploadDocument(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @Valid @RequestPart("meta") EmployeeDocumentRequest meta) {
        return employeeService.uploadDocument(id, file, meta);
    }

    @PatchMapping("/documents/{documentId}/verify")
    @PreAuthorize("hasAuthority('EMPLOYEE_EDIT')")
    public EmployeeDocumentResponse verifyDocument(@PathVariable Long documentId) {
        return employeeService.verifyDocument(documentId);
    }

    @DeleteMapping("/documents/{documentId}")
    @PreAuthorize("hasAuthority('EMPLOYEE_EDIT')")
    public ActionResponse deleteDocument(@PathVariable Long documentId) {
        employeeService.deleteDocument(documentId);
        return ActionResponse.ok("Document deleted");
    }
}
