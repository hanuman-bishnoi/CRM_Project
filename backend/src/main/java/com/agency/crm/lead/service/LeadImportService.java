package com.agency.crm.lead.service;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.lead.dto.LeadDtos.ImportErrorItem;
import com.agency.crm.lead.dto.LeadDtos.ImportMappingRequest;
import com.agency.crm.lead.dto.LeadDtos.ImportPreviewResponse;
import com.agency.crm.lead.dto.LeadDtos.ImportResultResponse;
import com.agency.crm.lead.dto.LeadDtos.ImportValidationResponse;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.entity.LeadAssignment;
import com.agency.crm.lead.entity.LeadImportBatch;
import com.agency.crm.lead.entity.LeadImportError;
import com.agency.crm.lead.entity.LeadStatus;
import com.agency.crm.lead.repository.LeadActivityRepository;
import com.agency.crm.lead.repository.LeadImportBatchRepository;
import com.agency.crm.lead.repository.LeadImportErrorRepository;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.lead.repository.LeadSourceRepository;
import com.agency.crm.lead.repository.LeadStatusRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Four-step Excel/CSV lead import (blueprint screens LD-08 to LD-12):
 * upload and preview, map columns, validate, then import with a downloadable
 * error report for the rows that failed.
 */
@Service
@RequiredArgsConstructor
public class LeadImportService {

    /** Lead fields an uploaded column can be mapped to. */
    private static final Map<String, String> MAPPABLE_FIELDS = Map.ofEntries(
            Map.entry("name", "Name"),
            Map.entry("phone", "Phone"),
            Map.entry("altPhone", "Alternate phone"),
            Map.entry("email", "Email"),
            Map.entry("city", "City"),
            Map.entry("state", "State"),
            Map.entry("pincode", "PIN code"),
            Map.entry("address", "Address"),
            Map.entry("requirement", "Requirement"),
            Map.entry("budget", "Budget"));

    private static final List<String> TEMPLATE_HEADERS = List.of(
            "Name", "Phone", "Alternate Phone", "Email", "City", "State", "PIN Code",
            "Address", "Requirement", "Budget");

    private final LeadRepository leadRepository;
    private final LeadStatusRepository statusRepository;
    private final LeadSourceRepository sourceRepository;
    private final LeadImportBatchRepository batchRepository;
    private final LeadImportErrorRepository errorRepository;
    private final LeadActivityRepository activityRepository;
    private final LeadAssignmentService assignmentService;
    private final ExcelService excelService;
    private final FileService fileService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final DataScopeResolver scopes;

    // -------------------------------------------------- step 1: upload

    @Transactional
    public ImportPreviewResponse upload(MultipartFile file) {
        FileUpload stored = fileService.upload(file, FileUpload.Category.IMPORT, "LEAD_IMPORT", null);

        ExcelService.SheetData sheet;
        try (var content = file.getInputStream()) {
            sheet = excelService.read(content, file.getOriginalFilename());
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_UNREADABLE", "The uploaded file could not be read");
        }

        if (sheet.rows().isEmpty()) {
            throw new BusinessRuleException("FILE_EMPTY", "The file has headers but no data rows");
        }

        LeadImportBatch batch = new LeadImportBatch();
        batch.setFileName(file.getOriginalFilename());
        batch.setFileId(stored.getId());
        batch.setTotalRows(sheet.rowCount());
        batch.setStatus(LeadImportBatch.Status.MAPPING);
        LeadImportBatch saved = batchRepository.save(batch);

        return new ImportPreviewResponse(saved.getId(), batch.getFileName(), sheet.headers(),
                sheet.rows().stream().limit(5).toList(), sheet.rowCount(),
                suggestMapping(sheet.headers()));
    }

    /** Guesses the mapping from common header spellings so most files map themselves. */
    private Map<String, String> suggestMapping(List<String> headers) {
        Map<String, String> mapping = new LinkedHashMap<>();
        for (String header : headers) {
            String normalised = header.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
            String field = switch (normalised) {
                case "name", "fullname", "customername", "leadname", "contactname" -> "name";
                case "phone", "mobile", "mobileno", "phoneno", "contact", "contactno",
                     "phonenumber", "mobilenumber" -> "phone";
                case "altphone", "alternatephone", "phone2", "mobile2", "altmobile" -> "altPhone";
                case "email", "emailid", "emailaddress" -> "email";
                case "city", "town" -> "city";
                case "state" -> "state";
                case "pincode", "pin", "zip", "zipcode", "postalcode" -> "pincode";
                case "address", "fulladdress" -> "address";
                case "requirement", "requirements", "query", "message", "notes", "comment" -> "requirement";
                case "budget", "amount", "value" -> "budget";
                default -> null;
            };
            if (field != null && !mapping.containsValue(field)) {
                mapping.put(header, field);
            }
        }
        return mapping;
    }

    // --------------------------------------- steps 2 to 4: map and import

    @Transactional
    public ImportValidationResponse validate(ImportMappingRequest request) {
        LeadImportBatch batch = accessibleBatch(request.batchId(), false);
        ValidatedBatch validation = validateRows(batch, request);
        return new ImportValidationResponse(batch.getId(), validation.totalRows(), validation.rows().size(),
                validation.invalid(), validation.duplicates(), firstErrors(validation.errors()));
    }

    @Transactional
    public ImportResultResponse process(ImportMappingRequest request) {
        LeadImportBatch batch = accessibleBatch(request.batchId(), true);
        ValidatedBatch validation = validateRows(batch, request);
        LeadStatus defaultStatus = statusRepository.findFirstByDefaultStatusTrueAndDeletedAtIsNull()
                .orElseThrow(() -> new BusinessRuleException("NO_DEFAULT_STATUS",
                        "No default lead status is configured"));
        Long sourceId = resolveSourceId(request.defaultSourceId());
        var assignMode = parseAssignMode(request.assignMode());
        if (assignMode == LeadImportBatch.AssignMode.SINGLE_USER && request.assignUserId() == null) {
            throw new BusinessRuleException("ASSIGNEE_REQUIRED", "Select a user for single-user assignment");
        }
        if (assignMode == LeadImportBatch.AssignMode.ROUND_ROBIN && request.assignToTeamId() == null) {
            throw new BusinessRuleException("TEAM_REQUIRED", "Select a team for round-robin assignment");
        }

        batch.setColumnMapping(writeJson(request.columnMapping()));
        batch.setDefaultSourceId(sourceId);
        batch.setAssignToTeamId(request.assignToTeamId());
        batch.setAssignMode(assignMode);
        batch.setAssignUserId(request.assignUserId());
        batch.setStatus(LeadImportBatch.Status.PROCESSING);
        batch.setStartedAt(Instant.now());

        for (ValidatedRow row : validation.rows()) {
            Map<String, String> values = row.values();
            Lead lead = new Lead();
            lead.setName(limit(values.get("name"), 120));
            lead.setPhone(row.phone());
            lead.setAltPhone(normalisePhone(values.get("altPhone")));
            lead.setEmail(limit(values.get("email"), 150));
            lead.setSourceId(sourceId);
            lead.setStatusId(defaultStatus.getId());
            lead.setCity(limit(values.get("city"), 80));
            lead.setState(limit(values.get("state"), 80));
            lead.setPincode(normalisePincode(values.get("pincode")));
            lead.setAddress(limit(values.get("address"), 300));
            lead.setRequirement(limit(values.get("requirement"), 2000));
            lead.setBudget(parseBudget(values.get("budget")));
            lead.setImportBatchId(batch.getId());
            lead.setTeamId(request.assignToTeamId());

            Lead saved = leadRepository.save(lead);
            applyImportAssignment(saved, batch);
            activityRepository.save(LeadActivity.of(saved.getId(), LeadActivity.ActivityType.CREATED,
                    "Imported from " + batch.getFileName(), "Row " + row.number()));
        }

        if (!validation.errors().isEmpty()) {
            errorRepository.saveAll(validation.errors());
            batch.setErrorReportFileId(buildErrorReport(batch, validation.errors()));
        }
        batch.setTotalRows(validation.totalRows());
        batch.setSuccessRows(validation.rows().size());
        batch.setFailedRows(validation.invalid());
        batch.setDuplicateRows(validation.duplicates());
        batch.setStatus(LeadImportBatch.Status.COMPLETED);
        batch.setFinishedAt(Instant.now());
        auditService.record("LeadImportBatch", batch.getId(), AuditLog.Action.IMPORT,
                "Imported %d lead(s), %d failed, %d duplicate(s)".formatted(
                        batch.getSuccessRows(), batch.getFailedRows(), batch.getDuplicateRows()));
        return toResult(batch, validation.errors());
    }

    private ValidatedBatch validateRows(LeadImportBatch batch, ImportMappingRequest request) {
        if (batch.getStatus() == LeadImportBatch.Status.COMPLETED) {
            throw new BusinessRuleException("BATCH_ALREADY_PROCESSED", "This file has already been imported");
        }
        if (batch.getFileId() == null) {
            throw new BusinessRuleException("FILE_MISSING", "The uploaded file is no longer available");
        }
        ExcelService.SheetData sheet;
        try (var content = fileService.download(batch.getFileId()).content()) {
            sheet = excelService.read(content, batch.getFileName());
        } catch (IOException ex) {
            throw new BusinessRuleException("FILE_UNREADABLE", "The stored file could not be read");
        }

        Map<String, String> mapping = request.columnMapping();
        Set<String> mappedFields = new HashSet<>(mapping.values());
        if (!mappedFields.contains("name") || !mappedFields.contains("phone")
                || mappedFields.size() != mapping.size() || !MAPPABLE_FIELDS.keySet().containsAll(mappedFields)
                || !sheet.headers().containsAll(mapping.keySet())) {
            throw new BusinessRuleException("MAPPING_INVALID", "Map Name and Phone and select each destination field once");
        }

        var rows = new ArrayList<ValidatedRow>();
        var errors = new ArrayList<LeadImportError>();
        var seenPhones = new HashSet<String>();
        int duplicates = 0;
        for (int index = 0; index < sheet.rows().size(); index++) {
            int rowNumber = index + 2;
            Map<String, String> row = sheet.rows().get(index);
            Map<String, String> values = applyMapping(row, mapping);
            String name = trimmed(values.get("name"));
            String phone = normalisePhone(values.get("phone"));
            String email = trimmed(values.get("email"));
            LeadImportError failure;
            if (name == null || name.isEmpty()) {
                failure = error(batch.getId(), rowNumber, "Name", "REQUIRED", "Name is empty", row);
            } else if (phone == null) {
                failure = error(batch.getId(), rowNumber, "Phone", "INVALID_PHONE",
                        "Phone must be a 10 digit Indian mobile number starting 6-9", row);
            } else if (email != null && !email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                failure = error(batch.getId(), rowNumber, "Email", "INVALID_EMAIL", "Email format is not valid", row);
            } else if (!seenPhones.add(phone)) {
                duplicates++;
                failure = error(batch.getId(), rowNumber, "Phone", "DUPLICATE_IN_FILE",
                        "This phone appears more than once in the file", row);
            } else if (leadRepository.existsByPhoneAndDeletedAtIsNull(phone)
                    || (request.skipDuplicates() && !leadRepository.findPossibleDuplicates(phone, email == null ? "" : email).isEmpty())) {
                duplicates++;
                failure = error(batch.getId(), rowNumber, "Phone", "DUPLICATE_EXISTING",
                        "A lead with matching contact data already exists", row);
            } else {
                rows.add(new ValidatedRow(rowNumber, phone, values));
                continue;
            }
            errors.add(failure);
        }
        return new ValidatedBatch(sheet.rowCount(), rows, errors, errors.size() - duplicates, duplicates);
    }

    private LeadImportBatch accessibleBatch(Long id, boolean lock) {
        LeadImportBatch batch = (lock ? batchRepository.lockBatch(id) : batchRepository.findByIdAndDeletedAtIsNull(id))
                .orElseThrow(() -> new NotFoundException("Import batch", id));
        scopes.assertCanAccessOwner(batch.getCreatedBy());
        return batch;
    }

    private record ValidatedRow(int number, String phone, Map<String, String> values) {}
    private record ValidatedBatch(int totalRows, List<ValidatedRow> rows, List<LeadImportError> errors,
                                  int invalid, int duplicates) {}

    private void applyImportAssignment(Lead lead, LeadImportBatch batch) {
        switch (batch.getAssignMode()) {
            case SINGLE_USER -> {
                if (batch.getAssignUserId() != null) {
                    assignmentService.assign(lead, batch.getAssignUserId(),
                            LeadAssignment.Method.IMPORT, "Assigned during import");
                }
            }
            case ROUND_ROBIN -> {
                if (batch.getAssignToTeamId() != null) {
                    assignmentService.nextRoundRobinUser(batch.getAssignToTeamId())
                            .ifPresent(userId -> assignmentService.assign(lead, userId,
                                    LeadAssignment.Method.ROUND_ROBIN, "Round-robin during import"));
                }
            }
            case NONE -> { /* left unassigned on purpose */ }
        }
    }

    private Long buildErrorReport(LeadImportBatch batch, List<LeadImportError> errors) {
        List<ExcelService.Column<LeadImportError>> columns = List.of(
                new ExcelService.Column<>("Row", LeadImportError::getRowNumber),
                new ExcelService.Column<>("Column", LeadImportError::getColumnName),
                new ExcelService.Column<>("Error code", LeadImportError::getErrorCode),
                new ExcelService.Column<>("Message", LeadImportError::getErrorMessage),
                new ExcelService.Column<>("Original row", LeadImportError::getRawRow));

        byte[] content = excelService.write("Errors", columns, errors);
        FileUpload report = fileService.storeGenerated(content,
                "import-errors-" + batch.getId() + ".xlsx", "xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                FileUpload.Category.EXPORT, "LEAD_IMPORT_ERRORS", batch.getId());
        return report.getId();
    }

    // ------------------------------------------------------------- queries

    public Page<LeadImportBatch> history(Pageable pageable) {
        return scopes.visibleUserIds()
                .map(users -> batchRepository.findByCreatedByInAndDeletedAtIsNullOrderByCreatedAtDesc(users, pageable))
                .orElseGet(() -> batchRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable));
    }

    public ImportResultResponse result(Long batchId) {
        LeadImportBatch batch = accessibleBatch(batchId, false);
        return toResult(batch, errorRepository.findByBatchIdAndDeletedAtIsNullOrderByRowNumberAsc(batchId));
    }

    public FileService.FileContent errorReport(Long batchId) {
        Long fileId = accessibleBatch(batchId, false).getErrorReportFileId();
        if (fileId == null) throw new NotFoundException("Import error report", batchId);
        return fileService.download(fileId);
    }

    public byte[] template() {
        return excelService.template(TEMPLATE_HEADERS,
                List.of("Ramesh Kumar", "9876543210", "9123456780", "ramesh@example.com",
                        "Pune", "Maharashtra", "411001", "Flat 12, MG Road",
                        "Diabetes medicines refill", "2500"));
    }

    public Map<String, String> mappableFields() {
        return MAPPABLE_FIELDS;
    }

    // ------------------------------------------------------------- helpers

    private ImportResultResponse toResult(LeadImportBatch batch, List<LeadImportError> errors) {
        return new ImportResultResponse(batch.getId(), batch.getStatus().name(), batch.getTotalRows(),
                batch.getSuccessRows(), batch.getFailedRows(), batch.getDuplicateRows(),
                batch.getErrorReportFileId(), firstErrors(errors));
    }

    private List<ImportErrorItem> firstErrors(List<LeadImportError> errors) {
        return errors.stream()
                .limit(50)
                .map(error -> new ImportErrorItem(error.getRowNumber(), error.getColumnName(),
                        error.getErrorCode(), error.getErrorMessage()))
                .toList();
    }

    private Map<String, String> applyMapping(Map<String, String> row, Map<String, String> mapping) {
        Map<String, String> values = new LinkedHashMap<>();
        mapping.forEach((column, field) -> {
            if (field != null && !field.isBlank() && MAPPABLE_FIELDS.containsKey(field)) {
                values.put(field, row.get(column));
            }
        });
        return values;
    }

    private LeadImportError error(Long batchId, int rowNumber, String column, String code,
                                  String message, Map<String, String> row) {
        return LeadImportError.of(batchId, rowNumber, column, code, message, writeJson(row));
    }

    private Long resolveSourceId(Long requested) {
        if (requested != null) {
            return sourceRepository.findByIdAndDeletedAtIsNull(requested)
                    .orElseThrow(() -> new NotFoundException("Lead source", requested))
                    .getId();
        }
        return sourceRepository.findByCodeAndDeletedAtIsNull("IMPORT")
                .map(source -> source.getId())
                .orElseGet(() -> sourceRepository.findByActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc()
                        .stream().findFirst()
                        .map(source -> source.getId())
                        .orElseThrow(() -> new BusinessRuleException("NO_SOURCE",
                                "Create at least one lead source before importing")));
    }

    private LeadImportBatch.AssignMode parseAssignMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return LeadImportBatch.AssignMode.NONE;
        }
        try {
            return LeadImportBatch.AssignMode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_ASSIGN_MODE",
                    "Assign mode must be NONE, ROUND_ROBIN or SINGLE_USER");
        }
    }

    private String normalisePhone(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() > 10) {
            digits = digits.substring(digits.length() - 10);
        }
        return digits.matches("^[6-9]\\d{9}$") ? digits : null;
    }

    private String normalisePincode(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        return digits.length() == 6 ? digits : null;
    }

    private BigDecimal parseBudget(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(raw.replaceAll("[^0-9.]", ""));
            return value.signum() < 0 ? null : value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String trimmed(String value) {
        return value == null ? null : value.trim();
    }

    private String limit(String value, int max) {
        String trimmed = trimmed(value);
        if (trimmed == null || trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }
}
